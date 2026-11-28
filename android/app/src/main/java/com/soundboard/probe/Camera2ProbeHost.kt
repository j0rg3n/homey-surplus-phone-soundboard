package com.soundboard.probe

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Range
import android.util.Size
import android.view.Surface
import androidx.core.content.ContextCompat
import com.soundboard.ErrorCode
import com.soundboard.LockMode
import com.soundboard.ProbeEndReason
import com.soundboard.TimestampSource
import com.soundboard.protocol.ProbeApplied
import com.soundboard.protocol.ProbeRanges
import com.soundboard.protocol.Roi
import com.soundboard.protocol.SoundboardMessage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Camera2 implementation of the light probe session (SPEC §19.7.2). Lives while the probe screen is
 * showing. Frames go to an [ImageReader] only; the optional preview surface is for aiming.
 */
@SuppressLint("MissingPermission")
class Camera2ProbeHost(
    private val context: Context,
    /** Called with the capture size so the screen can size its preview; returns the surface or null. */
    private val previewSurface: (Size) -> Surface?,
    private val onStatus: (String) -> Unit,
    private val onRoi: (Roi) -> Unit,
) : ProbeHost {

    private enum class Phase { IDLE, SETTLING, LOCKING, RUNNING }

    private val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private val thread = HandlerThread("probe-camera").apply { start() }
    private val handler = Handler(thread.looper)

    private var camera: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var reader: ImageReader? = null
    private var emit: ((SoundboardMessage) -> Unit)? = null
    private var batcher: SampleBatcher? = null
    private var pairer: FramePairer? = null
    private var sessionId: String? = null
    private var ready: CompletableDeferred<ProbeApplied?>? = null

    @Volatile private var phase = Phase.IDLE
    @Volatile private var sampling = false
    private var frames = 0
    private var firstT = 0L
    private var lastT = 0L
    private var stableFrames = 0

    fun close() {
        stopSession(ProbeEndReason.STOPPED)
        thread.quitSafely()
    }

    override suspend fun startSession(start: SoundboardMessage.ProbeStart, emit: (SoundboardMessage) -> Unit): SoundboardMessage {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            return err(ErrorCode.CAMERA_PERMISSION_DENIED, "Camera permission not granted")
        }
        val id = manager.cameraIdList.firstOrNull {
            manager.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
        } ?: manager.cameraIdList.firstOrNull() ?: return err(ErrorCode.PROBE_UNSUPPORTED, "No camera")
        val chars = manager.getCameraCharacteristics(id)
        val info = readCameraInfo(id, chars)
        val verdict = CameraCapabilityReport.verdict(info)
        val mode = verdict.lockMode ?: return err(ErrorCode.PROBE_UNSUPPORTED, verdict.notes.joinToString(" "))

        this.emit = emit
        sessionId = start.sessionId
        frames = 0; firstT = 0; lastT = 0; stableFrames = 0
        onRoi(start.roi)

        val size = pickSize(chars)
        val monitorExpected = if (mode == LockMode.MANUAL) clampedManual(info, start) else null
        val monitor = LockMonitor(monitorExpected)
        batcher = SampleBatcher(start.sessionId, monitor)
        val arrival = if (verdict.timestampSource == TimestampSource.ARRIVAL) ({ SystemClock.elapsedRealtimeNanos() }) else null
        val p = FramePairer(start.roi, null, arrival) { frame ->
            if (frames == 0) firstT = frame.tNs
            lastT = frame.tNs
            frames++
            batcher?.add(frame)?.let { emit(it) }
            if (frames % 30 == 0) onStatus(status(mode, frame.exposureUs, frame.iso, monitor, frames))
        }
        pairer = p
        val deferred = CompletableDeferred<ProbeApplied?>()
        ready = deferred

        val imageReader = ImageReader.newInstance(size.width, size.height, ImageFormat.YUV_420_888, 4)
        reader = imageReader
        imageReader.setOnImageAvailableListener({ r ->
            val img = r.acquireNextImage() ?: return@setOnImageAvailableListener
            try {
                if (sampling) {
                    val pl = img.planes
                    val mean = RoiSampler.meanRgb(
                        img.width, img.height,
                        PlaneData(pl[0].buffer, pl[0].rowStride, pl[0].pixelStride),
                        PlaneData(pl[1].buffer, pl[1].rowStride, pl[1].pixelStride),
                        PlaneData(pl[2].buffer, pl[2].rowStride, pl[2].pixelStride),
                        start.roi,
                    )
                    p.onPixels(img.timestamp, mean)
                }
            } finally {
                img.close()
            }
        }, handler)

        val dev = try { openCamera(id) } catch (e: Exception) {
            teardownResources()
            return err(ErrorCode.CAMERA_BUSY, e.message ?: "Camera could not be opened")
        }
        camera = dev

        val targets = listOfNotNull(imageReader.surface, previewSurface(size))
        val captureSession = try { createSession(dev, targets) } catch (e: Exception) {
            teardownResources()
            return err(ErrorCode.CAMERA_BUSY, e.message ?: "Capture session failed")
        }
        session = captureSession

        val fpsRange = pickFps(info, start.fps)
        fun builder() = dev.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
            targets.forEach { addTarget(it) }
            set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, Range(fpsRange.first, fpsRange.second))
        }

        val callback = object : CameraCaptureSession.CaptureCallback() {
            override fun onCaptureCompleted(s: CameraCaptureSession, req: CaptureRequest, result: TotalCaptureResult) {
                val ts = result.get(CaptureResult.SENSOR_TIMESTAMP) ?: return
                val expNs = result.get(CaptureResult.SENSOR_EXPOSURE_TIME) ?: return
                val iso = result.get(CaptureResult.SENSOR_SENSITIVITY) ?: return
                val ae = result.get(CaptureResult.CONTROL_AE_STATE)
                val awb = result.get(CaptureResult.CONTROL_AWB_STATE)
                when (phase) {
                    Phase.SETTLING -> {
                        stableFrames = if (ae == CaptureResult.CONTROL_AE_STATE_CONVERGED) stableFrames + 1 else 0
                        if (stableFrames >= 3) lockNow(dev, captureSession, ::builder, this)
                    }
                    Phase.LOCKING -> if (ae == CaptureResult.CONTROL_AE_STATE_LOCKED) {
                        finishLock(expNs, iso, awb, fpsRange.second)
                    }
                    Phase.RUNNING -> pairer?.onMeta(ts, expNs, iso)
                    Phase.IDLE -> {}
                }
            }
        }

        try {
            if (mode == LockMode.MANUAL) {
                val (expUs, isoVal) = monitorExpected!!
                val b = builder().apply {
                    set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
                    set(CaptureRequest.SENSOR_EXPOSURE_TIME, expUs * 1000)
                    set(CaptureRequest.SENSOR_SENSITIVITY, isoVal)
                    set(CaptureRequest.CONTROL_AWB_LOCK, true)
                }
                phase = Phase.LOCKING
                // Manual: ignore the first few frames while the settings take effect, then run.
                var warm = 0
                captureSession.setRepeatingRequest(b.build(), object : CameraCaptureSession.CaptureCallback() {
                    override fun onCaptureCompleted(s: CameraCaptureSession, req: CaptureRequest, result: TotalCaptureResult) {
                        val expNs = result.get(CaptureResult.SENSOR_EXPOSURE_TIME) ?: return
                        val isoR = result.get(CaptureResult.SENSOR_SENSITIVITY) ?: return
                        val ts = result.get(CaptureResult.SENSOR_TIMESTAMP) ?: return
                        if (phase == Phase.LOCKING && ++warm >= 5) {
                            finishLock(expNs, isoR, result.get(CaptureResult.CONTROL_AWB_STATE), fpsRange.second)
                        } else if (phase == Phase.RUNNING) pairer?.onMeta(ts, expNs, isoR)
                    }
                }, handler)
            } else {
                val b = builder().apply {
                    set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                    set(CaptureRequest.CONTROL_AE_LOCK, false)
                    set(CaptureRequest.CONTROL_AWB_LOCK, false)
                }
                phase = Phase.SETTLING
                captureSession.setRepeatingRequest(b.build(), callback, handler)
                // SPEC: let auto-exposure converge for up to 2 s, then lock whatever it has.
                handler.postDelayed({ if (phase == Phase.SETTLING) lockNow(dev, captureSession, ::builder, callback) }, 2000)
            }
        } catch (e: Exception) {
            teardownResources()
            return err(ErrorCode.CAMERA_BUSY, e.message ?: "Could not start capture")
        }

        val applied = withTimeoutOrNull(6000) { deferred.await() }
        if (applied == null) {
            teardownResources()
            return err(ErrorCode.CAMERA_BUSY, "Exposure did not lock within 6 s")
        }
        onStatus("Locked ($mode) exp ${applied.exposureUs} us, ISO ${applied.iso}")
        return SoundboardMessage.ProbeReady(
            sessionId = start.sessionId,
            lockMode = mode,
            timestampSource = verdict.timestampSource,
            applied = applied,
            ranges = ProbeRanges(
                info.exposureRangeNs?.first?.div(1000) ?: 0, info.exposureRangeNs?.second?.div(1000) ?: 0,
                info.isoRange?.first ?: 0, info.isoRange?.second ?: 0, verdict.maxFps,
            ),
        )
    }

    private var awbLockedFlag = false

    private fun lockNow(
        dev: CameraDevice, s: CameraCaptureSession,
        builder: () -> CaptureRequest.Builder, cb: CameraCaptureSession.CaptureCallback,
    ) {
        if (phase != Phase.SETTLING) return
        phase = Phase.LOCKING
        val b = builder().apply {
            set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
            set(CaptureRequest.CONTROL_AE_LOCK, true)
            set(CaptureRequest.CONTROL_AWB_LOCK, true)
        }
        s.setRepeatingRequest(b.build(), cb, handler)
        // If the camera never reports LOCKED, give up waiting after 1.5 s and use what it is doing.
        handler.postDelayed({ if (phase == Phase.LOCKING) finishLock(0, 0, null, 0) }, 1500)
    }

    private fun finishLock(expNs: Long, iso: Int, awb: Int?, fps: Int) {
        if (phase != Phase.LOCKING) return
        awbLockedFlag = awb == CaptureResult.CONTROL_AWB_STATE_LOCKED
        phase = Phase.RUNNING
        sampling = true
        ready?.complete(ProbeApplied(expNs / 1000, iso, awbLockedFlag, fps))
    }

    override fun stopSession(reason: String) {
        val id = sessionId ?: return
        sessionId = null
        sampling = false
        phase = Phase.IDLE
        val e = emit
        val total = frames
        val span = (lastT - firstT) / 1e9
        val fps = if (total > 1 && span > 0) (total - 1) / span else 0.0
        val dropped = pairer?.dropped ?: 0
        batcher?.flush()?.let { e?.invoke(it) }
        teardownResources()
        e?.invoke(SoundboardMessage.ProbeEnd(id, reason, total, fps, dropped))
        onStatus("Idle")
    }

    private fun teardownResources() {
        sampling = false
        phase = Phase.IDLE
        ready?.complete(null)
        runCatching { session?.close() }
        runCatching { camera?.close() }
        runCatching { reader?.close() }
        session = null; camera = null; reader = null
    }

    private suspend fun openCamera(id: String): CameraDevice = suspendCancellableCoroutine { cont ->
        manager.openCamera(id, object : CameraDevice.StateCallback() {
            override fun onOpened(d: CameraDevice) {
                if (cont.isActive) cont.resume(d) else d.close()
            }
            override fun onDisconnected(d: CameraDevice) {
                d.close()
                if (cont.isActive) cont.resumeWithException(IllegalStateException("Camera disconnected")) else stopSession(ProbeEndReason.CAMERA_ERROR)
            }
            override fun onError(d: CameraDevice, error: Int) {
                d.close()
                val ex = IllegalStateException(if (error == ERROR_CAMERA_IN_USE) "Camera in use by another app" else "Camera error $error")
                if (cont.isActive) cont.resumeWithException(ex) else stopSession(ProbeEndReason.CAMERA_ERROR)
            }
        }, handler)
    }

    @Suppress("DEPRECATION")
    private suspend fun createSession(dev: CameraDevice, surfaces: List<Surface>): CameraCaptureSession =
        suspendCancellableCoroutine { cont ->
            dev.createCaptureSession(surfaces, object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(s: CameraCaptureSession) { if (cont.isActive) cont.resume(s) }
                override fun onConfigureFailed(s: CameraCaptureSession) {
                    if (cont.isActive) cont.resumeWithException(IllegalStateException("Configure failed"))
                }
            }, handler)
        }

    private fun pickSize(c: CameraCharacteristics): Size {
        val sizes = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)?.getOutputSizes(ImageFormat.YUV_420_888).orEmpty()
        // Small frames keep the per-frame ROI maths cheap; 4:3 matches most sensors.
        return sizes.filter { it.width * it.height <= 640 * 480 }.maxByOrNull { it.width * it.height }
            ?: sizes.minByOrNull { it.width * it.height } ?: Size(640, 480)
    }

    private fun pickFps(info: CameraInfo, cap: Int): Pair<Int, Int> =
        info.aeFpsRanges.filter { it.second <= cap }.maxWithOrNull(compareBy({ it.second }, { it.first }))
            ?: info.aeFpsRanges.minByOrNull { it.second } ?: (15 to 30)

    private fun clampedManual(info: CameraInfo, s: SoundboardMessage.ProbeStart): Pair<Long, Int> {
        val e = info.exposureRangeNs!!; val i = info.isoRange!!
        return (s.exposureUs * 1000).coerceIn(e.first, e.second) / 1000 to s.iso.coerceIn(i.first, i.second)
    }

    private fun status(mode: String, expUs: Long, iso: Int, m: LockMonitor, n: Int) =
        "$mode  exp $expUs us  ISO $iso  frames $n"

    private fun err(code: String, message: String) = SoundboardMessage.Error(null, code, message)
}
