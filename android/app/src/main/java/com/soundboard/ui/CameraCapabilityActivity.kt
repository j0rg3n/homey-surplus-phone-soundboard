package com.soundboard.ui

import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Bundle
import android.util.Log
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.soundboard.probe.CameraCapabilityReport
import com.soundboard.probe.CameraInfo

/** Shows what each camera reports, to answer SPEC §19.7.7 on the real phone. Needs no camera permission. */
class CameraCapabilityActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "Camera capabilities"

        val text = try {
            val manager = getSystemService(CAMERA_SERVICE) as CameraManager
            manager.cameraIdList.joinToString("\n") { id ->
                CameraCapabilityReport.toText(readInfo(id, manager.getCameraCharacteristics(id)))
            }.ifEmpty { "No cameras found." }
        } catch (e: Exception) {
            "Could not read cameras: ${e.message}"
        }
        text.lines().forEach { Log.i(TAG, it) }

        setContentView(ScrollView(this).apply {
            addView(TextView(this@CameraCapabilityActivity).apply {
                this.text = text
                typeface = android.graphics.Typeface.MONOSPACE
                textSize = 12f
                setPadding(24, 24, 24, 24)
                setTextIsSelectable(true)
            })
        })
    }

    private fun readInfo(id: String, c: CameraCharacteristics) = CameraInfo(
        id = id,
        facing = c.get(CameraCharacteristics.LENS_FACING),
        hardwareLevel = c.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL),
        capabilities = c.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)?.toList() ?: emptyList(),
        timestampSource = c.get(CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE),
        exposureRangeNs = c.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)?.let { it.lower to it.upper },
        isoRange = c.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)?.let { it.lower to it.upper },
        aeFpsRanges = c.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)?.map { it.lower to it.upper } ?: emptyList(),
        aeLockAvailable = c.get(CameraCharacteristics.CONTROL_AE_LOCK_AVAILABLE) == true,
        awbLockAvailable = c.get(CameraCharacteristics.CONTROL_AWB_LOCK_AVAILABLE) == true,
        resultKeys = c.availableCaptureResultKeys.map { it.name },
    )

    private companion object {
        const val TAG = "CameraCaps"
    }
}
