package com.glasscam.app

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.hardware.camera2.CaptureRequest
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Range
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.AspectRatio
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@androidx.annotation.OptIn(ExperimentalCamera2Interop::class)
class MainActivity : AppCompatActivity() {

    private lateinit var previewView: PreviewView
    private lateinit var gridOverlay: GridOverlay
    private lateinit var countdownText: TextView
    private lateinit var menuPanel: View
    private lateinit var shutterInner: View

    private var cameraProvider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var imageCapture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var recording: Recording? = null

    private var isVideo = false
    private var lensFacing = CameraSelector.LENS_FACING_BACK

    private var flashState = 0          // 0 off, 1 auto, 2 on (video: torch)
    private var stabilization = true
    private var qualityIndex = 0        // 0 = 1080p60, 1 = 1080p30, 2 = 2K30
    private var aspectIndex = 0         // photo only: 0 = 3:4, 1 = 9:16
    private var gridOn = false
    private var timerIndex = 0          // 0 off, 1 = 3s, 2 = 10s
    private var evIndex = 0

    private val qualityLabels = arrayOf("1080p 60", "1080p 30", "2K 30")
    private val timerSeconds = intArrayOf(0, 3, 10)
    private val evSteps = floatArrayOf(0f, 1f, 2f, -2f, -1f)
    private val handler = Handler(Looper.getMainLooper())

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            if (result[Manifest.permission.CAMERA] == true) {
                startCamera()
            } else {
                toast("ক্যামেরার পারমিশন লাগবে")
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        previewView = findViewById(R.id.previewView)
        gridOverlay = findViewById(R.id.gridOverlay)
        countdownText = findViewById(R.id.countdown)
        menuPanel = findViewById(R.id.menuPanel)
        shutterInner = findViewById(R.id.shutterInner)

        click(R.id.chipFlash) { cycleFlash() }
        click(R.id.chipStab) { toggleStabilization() }
        click(R.id.chipQuality) { cycleQuality() }
        click(R.id.chipAspect) { cycleAspect() }

        click(R.id.mFlash) { cycleFlash() }
        click(R.id.mStab) { toggleStabilization() }
        click(R.id.mAspect) { cycleAspect() }
        click(R.id.mQuality) { cycleQuality() }
        click(R.id.mExposure) { cycleExposure() }
        click(R.id.mGuides) { toggleGrid() }
        click(R.id.mTimer) { cycleTimer() }

        click(R.id.zoom05) { setZoom(0.5f) }
        click(R.id.zoom1) { setZoom(1f) }
        click(R.id.zoom2) { setZoom(2f) }
        click(R.id.zoom3) { setZoom(3f) }
        click(R.id.zoom5) { setZoom(5f) }

        click(R.id.menuButton) {
            menuPanel.visibility = if (menuPanel.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }
        click(R.id.flipButton) {
            if (recording != null) return@click
            lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK)
                CameraSelector.LENS_FACING_FRONT else CameraSelector.LENS_FACING_BACK
            bindCamera()
        }
        click(R.id.modeVideo) { switchMode(true) }
        click(R.id.modePhoto) { switchMode(false) }
        click(R.id.shutterButton) { onShutter() }

        updateUi()

        val needed = arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
        if (needed.all { ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED }) {
            startCamera()
        } else {
            permissionLauncher.launch(needed)
        }
    }

    override fun onDestroy() {
        recording?.stop()
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    // ---------------------------------------------------------------- camera

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            cameraProvider = future.get()
            bindCamera()
        }, ContextCompat.getMainExecutor(this))
    }

    private fun bindCamera() {
        val provider = cameraProvider ?: return
        provider.unbindAll()

        val ratio = if (isVideo || aspectIndex == 1) AspectRatio.RATIO_16_9 else AspectRatio.RATIO_4_3
        val preview = Preview.Builder().setTargetAspectRatio(ratio).build()
            .also { it.setSurfaceProvider(previewView.surfaceProvider) }
        val selector = CameraSelector.Builder().requireLensFacing(lensFacing).build()

        try {
            if (!isVideo) {
                videoCapture = null
                imageCapture = ImageCapture.Builder()
                    .setTargetAspectRatio(ratio)
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .setFlashMode(
                        when (flashState) {
                            1 -> ImageCapture.FLASH_MODE_AUTO
                            2 -> ImageCapture.FLASH_MODE_ON
                            else -> ImageCapture.FLASH_MODE_OFF
                        }
                    )
                    .build()
                camera = provider.bindToLifecycle(this, selector, preview, imageCapture)
            } else {
                imageCapture = null
                val quality = if (qualityIndex == 2) Quality.QHD else Quality.FHD
                val recorder = Recorder.Builder()
                    .setQualitySelector(
                        QualitySelector.from(quality, FallbackStrategy.lowerQualityOrHigherThan(Quality.HD))
                    )
                    .build()
                val fps = if (qualityIndex == 0) 60 else 30
                val builder = VideoCapture.Builder(recorder)
                Camera2Interop.Extender(builder)
                    .setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, Range(fps, fps))
                builder.setVideoStabilizationEnabled(stabilization)
                videoCapture = builder.build()
                camera = provider.bindToLifecycle(this, selector, preview, videoCapture)
            }
            applyEv()
            setZoom(1f)
        } catch (e: Exception) {
            toast("ক্যামেরা চালু হয়নি: ${e.message}")
        }
    }

    // --------------------------------------------------------------- actions

    private fun onShutter() {
        if (recording != null) {
            stopRecording()
            return
        }
        val seconds = timerSeconds[timerIndex]
        if (seconds == 0) doCapture() else runCountdown(seconds)
    }

    private fun runCountdown(left: Int) {
        if (left <= 0) {
            countdownText.visibility = View.GONE
            doCapture()
            return
        }
        countdownText.text = left.toString()
        countdownText.visibility = View.VISIBLE
        handler.postDelayed({ runCountdown(left - 1) }, 1000)
    }

    private fun doCapture() {
        if (isVideo) startRecording() else takePhoto()
    }

    private fun timestamp(): String =
        SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())

    private fun takePhoto() {
        val ic = imageCapture ?: return
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "GlassCam_${timestamp()}")
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/GlassCam")
        }
        val options = ImageCapture.OutputFileOptions.Builder(
            contentResolver, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values
        ).build()
        ic.takePicture(options, ContextCompat.getMainExecutor(this),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    toast("ছবি সেভ হয়েছে (Pictures/GlassCam)")
                }

                override fun onError(exc: ImageCaptureException) {
                    toast("ছবি সেভ হয়নি: ${exc.message}")
                }
            })
    }

    private fun startRecording() {
        val vc = videoCapture ?: return
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "GlassCam_${timestamp()}")
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "Movies/GlassCam")
        }
        val options = MediaStoreOutputOptions.Builder(
            contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        ).setContentValues(values).build()

        var pending = vc.output.prepareRecording(this, options)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            == PackageManager.PERMISSION_GRANTED
        ) {
            pending = pending.withAudioEnabled()
        }
        recording = pending.start(ContextCompat.getMainExecutor(this)) { event ->
            when (event) {
                is VideoRecordEvent.Start -> {
                    shutterInner.setBackgroundResource(R.drawable.shutter_record)
                    shutterInner.scaleX = 0.6f
                    shutterInner.scaleY = 0.6f
                    if (flashState == 2) camera?.cameraControl?.enableTorch(true)
                }
                is VideoRecordEvent.Finalize -> {
                    camera?.cameraControl?.enableTorch(false)
                    recording = null
                    updateUi()
                    if (event.hasError()) toast("ভিডিও সেভ হয়নি (কোড ${event.error})")
                    else toast("ভিডিও সেভ হয়েছে (Movies/GlassCam)")
                }
                else -> {}
            }
        }
    }

    private fun stopRecording() {
        recording?.stop()
    }

    private fun switchMode(video: Boolean) {
        if (recording != null || isVideo == video) return
        isVideo = video
        bindCamera()
        updateUi()
    }

    // --------------------------------------------------------------- toggles

    private fun cycleFlash() {
        flashState = (flashState + 1) % 3
        imageCapture?.flashMode = when (flashState) {
            1 -> ImageCapture.FLASH_MODE_AUTO
            2 -> ImageCapture.FLASH_MODE_ON
            else -> ImageCapture.FLASH_MODE_OFF
        }
        updateUi()
    }

    private fun toggleStabilization() {
        stabilization = !stabilization
        if (isVideo && recording == null) bindCamera()
        updateUi()
    }

    private fun cycleQuality() {
        if (recording != null) return
        qualityIndex = (qualityIndex + 1) % 3
        if (isVideo) bindCamera()
        updateUi()
    }

    private fun cycleAspect() {
        if (isVideo) {
            toast("ভিডিও সবসময় 16:9")
            return
        }
        aspectIndex = (aspectIndex + 1) % 2
        bindCamera()
        updateUi()
    }

    private fun toggleGrid() {
        gridOn = !gridOn
        gridOverlay.visibility = if (gridOn) View.VISIBLE else View.GONE
        updateUi()
    }

    private fun cycleTimer() {
        timerIndex = (timerIndex + 1) % 3
        updateUi()
    }

    private fun cycleExposure() {
        evIndex = (evIndex + 1) % evSteps.size
        applyEv()
        updateUi()
    }

    private fun applyEv() {
        val cam = camera ?: return
        val state = cam.cameraInfo.exposureState
        if (!state.isExposureCompensationSupported) return
        val step = state.exposureCompensationStep.toFloat()
        val range = state.exposureCompensationRange
        val index = (evSteps[evIndex] / step).roundToInt().coerceIn(range.lower, range.upper)
        cam.cameraControl.setExposureCompensationIndex(index)
    }

    private fun setZoom(ratio: Float) {
        val cam = camera ?: return
        val zs = cam.cameraInfo.zoomState.value
        val min = zs?.minZoomRatio ?: 1f
        val max = zs?.maxZoomRatio ?: 1f
        cam.cameraControl.setZoomRatio(ratio.coerceIn(min, max))
        listOf(R.id.zoom05 to 0.5f, R.id.zoom1 to 1f, R.id.zoom2 to 2f, R.id.zoom3 to 3f, R.id.zoom5 to 5f)
            .forEach { (id, r) ->
                findViewById<TextView>(id).setTextColor(
                    ContextCompat.getColor(this, if (r == ratio) R.color.accent else R.color.white)
                )
            }
    }

    // -------------------------------------------------------------------- ui

    private fun updateUi() {
        val accent = ContextCompat.getColor(this, R.color.accent)
        val white = ContextCompat.getColor(this, R.color.white)
        val flashLabel = arrayOf("OFF", "AUTO", "ON")[flashState]
        val timerLabel = if (timerIndex == 0) "OFF" else "${timerSeconds[timerIndex]}s"
        val evLabel = (if (evSteps[evIndex] > 0) "+" else "") + evSteps[evIndex].toInt()

        text(R.id.chipFlash, "⚡ $flashLabel", if (flashState > 0) accent else white)
        text(R.id.chipStab, "STAB", if (stabilization) accent else white)
        text(R.id.chipQuality, qualityLabels[qualityIndex], white)
        text(R.id.chipAspect, if (isVideo) "16:9" else if (aspectIndex == 0) "3:4" else "9:16", white)

        text(R.id.mFlash, "⚡\nFLASH $flashLabel", if (flashState > 0) accent else white)
        text(R.id.mStab, "▣\nSTABILIZATION", if (stabilization) accent else white)
        text(R.id.mAspect, "⛶\nASPECT", white)
        text(R.id.mQuality, "HD\nQUALITY", white)
        text(R.id.mExposure, "±\nEXPOSURE $evLabel", if (evIndex != 0) accent else white)
        text(R.id.mGuides, "▦\nGUIDES", if (gridOn) accent else white)
        text(R.id.mTimer, "⏱\nTIMER $timerLabel", if (timerIndex != 0) accent else white)

        text(R.id.modeVideo, "VIDEO", if (isVideo) accent else white)
        text(R.id.modePhoto, "PHOTO", if (!isVideo) accent else white)

        shutterInner.scaleX = 1f
        shutterInner.scaleY = 1f
        shutterInner.setBackgroundResource(if (isVideo) R.drawable.shutter_record else R.drawable.shutter_photo)
        findViewById<View>(R.id.chipStab).visibility = if (isVideo) View.VISIBLE else View.GONE
    }

    private fun text(id: Int, value: String, color: Int) {
        findViewById<TextView>(id).apply {
            text = value
            setTextColor(color)
        }
    }

    private fun click(id: Int, action: () -> Unit) {
        findViewById<View>(id).setOnClickListener { action() }
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }
}
