package dev.antigravity.neuroshield.app.camera

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import android.util.Log
import android.util.Size
import android.view.Surface
import android.view.TextureView
import dev.antigravity.neuroshield.core.ai.domain.Frame
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Camera2 preview on a TextureView plus a YUV_420_888 ImageReader stream for inference.
 * [onFrameAvailable] gets a [Frame] over the Image's own plane buffers, so nothing is copied; the
 * frame is valid only until the callback returns.
 */
class Camera2PreviewManager(
    private val context: Context,
    private val onFrameAvailable: (frame: Frame, isFront: Boolean) -> Unit
) {
    companion object {
        private const val TAG = "Camera2PreviewManager"
        private const val DEFAULT_PREVIEW_WIDTH = 1280
        private const val DEFAULT_PREVIEW_HEIGHT = 720
        private const val DEFAULT_INFERENCE_WIDTH = 640
        private const val DEFAULT_INFERENCE_HEIGHT = 480
    }

    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var imageReader: ImageReader? = null

    private var backgroundThread: HandlerThread? = null
    private var backgroundHandler: Handler? = null

    private var surfaceTexture: SurfaceTexture? = null
    private var currentTextureView: WeakReference<TextureView>? = null
    private var isFrontFacing: Boolean = true

    private var previewSize: Size = Size(DEFAULT_PREVIEW_WIDTH, DEFAULT_PREVIEW_HEIGHT)
    private var inferenceSize: Size = Size(DEFAULT_INFERENCE_WIDTH, DEFAULT_INFERENCE_HEIGHT)

    // shortcut: used as the frame rotation, which is right for a portrait screen only (configureTransform
    // makes the same assumption); combine with the display rotation when landscape is supported
    private var sensorOrientation: Int = 0

    private val isProcessingFrame = AtomicBoolean(false)

    fun startBackgroundThread() {
        if (backgroundThread == null) {
            backgroundThread = HandlerThread("camera-buffer-handler", Process.THREAD_PRIORITY_DISPLAY).apply {
                start()
                backgroundHandler = Handler(looper)
            }
        }
    }

    fun stopBackgroundThread() {
        backgroundThread?.quitSafely()
        try {
            backgroundThread?.join()
            backgroundThread = null
            backgroundHandler = null
        } catch (e: InterruptedException) {
            Log.e(TAG, "Error stopping background thread", e)
        }
    }

    fun attachTextureView(textureView: TextureView, isFront: Boolean = true) {
        this.isFrontFacing = isFront
        this.currentTextureView = WeakReference(textureView)
        if (textureView.isAvailable) {
            surfaceTexture = textureView.surfaceTexture
            updateTransform(textureView.width, textureView.height, textureView)
            openCamera(textureView.width, textureView.height)
        } else {
            textureView.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                    surfaceTexture = st
                    updateTransform(width, height, textureView)
                    openCamera(width, height)
                }

                override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {
                    surfaceTexture = st
                    updateTransform(width, height, textureView)
                }

                override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                    closeCamera()
                    surfaceTexture = null
                    return true
                }

                override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
            }
        }
    }

    fun configureTransform(viewWidth: Int, viewHeight: Int, textureView: TextureView) {
        if (viewWidth == 0 || viewHeight == 0) return
        val matrix = Matrix()
        val centerX = viewWidth / 2f
        val centerY = viewHeight / 2f

        // In portrait mode, camera sensor output is landscape (e.g. 1280x720):
        // Buffer dimensions in portrait are previewSize.height (720) x previewSize.width (1280)
        val bufferW = previewSize.height.toFloat()
        val bufferH = previewSize.width.toFloat()
        val cameraAspect = bufferW / bufferH
        val viewAspect = viewWidth.toFloat() / viewHeight.toFloat()

        // Center-Crop calculation to fill view without ANY aspect ratio distortion
        val scaleX: Float
        val scaleY: Float
        if (viewAspect > cameraAspect) {
            scaleX = 1f
            scaleY = viewAspect / cameraAspect
        } else {
            scaleX = cameraAspect / viewAspect
            scaleY = 1f
        }

        matrix.setScale(scaleX, scaleY, centerX, centerY)
        textureView.setTransform(matrix)
    }

    fun updateTransform(viewWidth: Int, viewHeight: Int, textureView: TextureView) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            configureTransform(viewWidth, viewHeight, textureView)
        } else {
            mainHandler.post { configureTransform(viewWidth, viewHeight, textureView) }
        }
    }

    fun switchCamera(isFront: Boolean) {
        if (this.isFrontFacing == isFront && cameraDevice != null) return
        this.isFrontFacing = isFront
        closeCamera()
        surfaceTexture?.let {
            currentTextureView?.get()?.let { tv ->
                openCamera(tv.width, tv.height)
            } ?: openCamera(previewSize.width, previewSize.height)
        }
    }

    @SuppressLint("MissingPermission")
    fun openCamera(width: Int, height: Int) {
        startBackgroundThread()
        val handler = backgroundHandler ?: return

        val cameraId = getCameraId(isFrontFacing) ?: run {
            Log.e(TAG, "No suitable camera found for isFront=$isFrontFacing")
            return
        }

        try {
            // Select optimal HD resolution from camera capabilities
            val chars = cameraManager.getCameraCharacteristics(cameraId)
            sensorOrientation = chars.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 0

            val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            val previewSizes = map?.getOutputSizes(SurfaceTexture::class.java)
            val yuvSizes = map?.getOutputSizes(ImageFormat.YUV_420_888)

            // Select HD preview size (1280x720, 1920x1080 or standard 4:3 fallback)
            previewSize = previewSizes?.firstOrNull { it.width == 1280 && it.height == 720 }
                ?: previewSizes?.firstOrNull { it.width == 1920 && it.height == 1080 }
                ?: previewSizes?.firstOrNull { it.width == 1280 && it.height == 960 }
                ?: previewSizes?.firstOrNull { it.width >= 1280 }
                ?: Size(DEFAULT_PREVIEW_WIDTH, DEFAULT_PREVIEW_HEIGHT)

            // Select crisp VGA inference size (640x480 or matching preview aspect ratio)
            val previewAspect = previewSize.width.toFloat() / previewSize.height.toFloat()
            inferenceSize = yuvSizes?.filter { it.width in 480..1280 }
                ?.minByOrNull { kotlin.math.abs((it.width.toFloat() / it.height.toFloat()) - previewAspect) }
                ?: yuvSizes?.firstOrNull { it.width == 640 && it.height == 480 }
                ?: Size(DEFAULT_INFERENCE_WIDTH, DEFAULT_INFERENCE_HEIGHT)

            currentTextureView?.get()?.let { tv ->
                updateTransform(tv.width, tv.height, tv)
            }

            setupImageReader()

            cameraManager.openCamera(cameraId, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    cameraDevice = camera
                    createCaptureSession()
                }

                override fun onDisconnected(camera: CameraDevice) {
                    closeCamera()
                }

                override fun onError(camera: CameraDevice, error: Int) {
                    Log.e(TAG, "CameraDevice error: $error")
                    closeCamera()
                }
            }, handler)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to open camera $cameraId", e)
        }
    }

    private fun setupImageReader() {
        imageReader?.close()
        imageReader = ImageReader.newInstance(
            inferenceSize.width,
            inferenceSize.height,
            ImageFormat.YUV_420_888,
            2
        ).apply {
            setOnImageAvailableListener({ reader ->
                val image = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
                try {
                    // Drop frame if AI inference pipeline is currently busy
                    if (isProcessingFrame.compareAndSet(false, true)) {
                        try {
                            val planes = image.planes
                            val frame = Frame.yuv420(
                                y = planes[0].buffer,
                                u = planes[1].buffer,
                                v = planes[2].buffer,
                                width = image.width,
                                height = image.height,
                                yRowStride = planes[0].rowStride,
                                uvRowStride = planes[1].rowStride,
                                uvPixelStride = planes[1].pixelStride,
                                rotationDegrees = sensorOrientation
                            )
                            onFrameAvailable(frame, isFrontFacing)
                        } finally {
                            isProcessingFrame.set(false)
                        }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error in frame processing", e)
                } finally {
                    image.close()
                }
            }, backgroundHandler)
        }
    }

    fun notifyFrameProcessed() {
        isProcessingFrame.set(false)
    }

    private fun createCaptureSession() {
        val camera = cameraDevice ?: return
        val st = surfaceTexture ?: return
        val reader = imageReader ?: return
        val handler = backgroundHandler ?: return

        try {
            st.setDefaultBufferSize(previewSize.width, previewSize.height)
            val previewSurface = Surface(st)
            val readerSurface = reader.surface

            currentTextureView?.get()?.let { tv ->
                updateTransform(tv.width, tv.height, tv)
            }

            val requestBuilder = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                addTarget(previewSurface)
                addTarget(readerSurface)
            }

            // The replacement, createCaptureSession(SessionConfiguration), needs API 28; minSdk is 26.
            @Suppress("DEPRECATION")
            camera.createCaptureSession(
                listOf(previewSurface, readerSurface),
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(session: CameraCaptureSession) {
                        if (cameraDevice == null) return
                        captureSession = session
                        try {
                            requestBuilder.set(
                                CaptureRequest.CONTROL_AF_MODE,
                                CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
                            )
                            session.setRepeatingRequest(requestBuilder.build(), null, handler)
                        } catch (e: Exception) {
                            Log.e(TAG, "Failed to set repeating preview request", e)
                        }
                    }

                    override fun onConfigureFailed(session: CameraCaptureSession) {
                        Log.e(TAG, "CaptureSession configuration failed")
                    }
                },
                handler
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to create capture session", e)
        }
    }

    fun closeCamera() {
        try {
            captureSession?.close()
            captureSession = null
            cameraDevice?.close()
            cameraDevice = null
            imageReader?.close()
            imageReader = null
        } catch (e: Exception) {
            Log.e(TAG, "Error closing camera", e)
        }
    }

    private fun getCameraId(front: Boolean): String? {
        val targetFacing = if (front) {
            CameraCharacteristics.LENS_FACING_FRONT
        } else {
            CameraCharacteristics.LENS_FACING_BACK
        }
        for (id in cameraManager.cameraIdList) {
            val chars = cameraManager.getCameraCharacteristics(id)
            val facing = chars.get(CameraCharacteristics.LENS_FACING)
            val orient = chars.get(CameraCharacteristics.SENSOR_ORIENTATION)
            Log.i(TAG, "Available Camera $id: facing=$facing (FRONT=${CameraCharacteristics.LENS_FACING_FRONT}, BACK=${CameraCharacteristics.LENS_FACING_BACK}), orient=$orient")
            if (facing == targetFacing) {
                Log.i(TAG, "Selected Camera $id for front=$front")
                return id
            }
        }
        val fallback = cameraManager.cameraIdList.firstOrNull()
        Log.w(TAG, "Fallback to Camera $fallback for front=$front")
        return fallback
    }
}
