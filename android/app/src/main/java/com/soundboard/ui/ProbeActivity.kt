package com.soundboard.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.SurfaceTexture
import android.os.Bundle
import android.util.Size
import android.view.Gravity
import android.view.Surface
import android.view.TextureView
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.soundboard.probe.Camera2ProbeHost
import com.soundboard.probe.ProbeHubHolder

/**
 * The light probe screen (SPEC §19.7.2). While it is showing, a paired client can start a probe
 * session; leaving the screen ends any session and detaches from the hub.
 */
class ProbeActivity : AppCompatActivity() {

    private lateinit var textureView: TextureView
    private lateinit var roiOverlay: RoiOverlayView
    private lateinit var statusView: TextView
    private var host: Camera2ProbeHost? = null

    private val askCamera = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        statusView.text = if (granted) "Waiting for a client to start a probe session" else "Camera permission denied: the probe cannot run"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "Light probe"
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        textureView = TextureView(this)
        roiOverlay = RoiOverlayView(this)
        statusView = TextView(this).apply {
            textSize = 14f
            typeface = android.graphics.Typeface.MONOSPACE
            setPadding(24, 16, 24, 16)
            text = "Waiting for a client to start a probe session"
        }
        val preview = FrameLayout(this).apply {
            addView(textureView, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            addView(roiOverlay, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(preview, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
            addView(statusView, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { gravity = Gravity.BOTTOM })
        })

        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            askCamera.launch(Manifest.permission.CAMERA)
        }
    }

    override fun onResume() {
        super.onResume()
        val h = Camera2ProbeHost(
            context = this,
            previewSurface = { size -> makePreviewSurface(size) },
            onStatus = { text -> runOnUiThread { statusView.text = text } },
            onRoi = { roi -> roiOverlay.roi = roi },
        )
        host = h
        ProbeHubHolder.hub.attach(h)
    }

    override fun onPause() {
        host?.let {
            ProbeHubHolder.hub.detach(it)
            it.close()
        }
        host = null
        super.onPause()
    }

    private fun makePreviewSurface(size: Size): Surface? {
        val st: SurfaceTexture = textureView.surfaceTexture ?: return null
        st.setDefaultBufferSize(size.width, size.height)
        return Surface(st)
    }
}
