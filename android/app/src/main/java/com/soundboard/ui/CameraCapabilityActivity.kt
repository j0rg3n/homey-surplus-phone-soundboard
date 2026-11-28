package com.soundboard.ui

import android.hardware.camera2.CameraManager
import android.os.Bundle
import android.util.Log
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.soundboard.probe.CameraCapabilityReport
import com.soundboard.probe.readCameraInfo

/** Shows what each camera reports, to answer SPEC §19.7.7 on the real phone. Needs no camera permission. */
class CameraCapabilityActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "Camera capabilities"

        val text = try {
            val manager = getSystemService(CAMERA_SERVICE) as CameraManager
            manager.cameraIdList.joinToString("\n") { id ->
                CameraCapabilityReport.toText(readCameraInfo(id, manager.getCameraCharacteristics(id)))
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

    private companion object {
        const val TAG = "CameraCaps"
    }
}
