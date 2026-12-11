package dev.antigravity.neuroshield.app.camera

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.util.Log
import android.util.Size
import android.view.Surface
import android.view.TextureView
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean

/**
 * High-performance, zero-dependency Camera2 Manager.
 * Streams physical camera feed to TextureView preview and extracts YUV_420_888 DirectByteBuffer
 * frames via ImageReader for on-device AI inference without intermediate Bitmap allocation.
 */
class Camera2PreviewManager(
    private val context: Context,
    private val onFrameAvailable: (buffer: ByteBuffer, width: Int, height: Int, isFront: Boolean) -> Unit
) {
    companion object {
        private const val TAG = "Camera2PreviewManager"
        private const val TARGET_INFERENCE_WIDTH = 320
        private const val TARGET_INFERENCE_HEIGHT = 240
    }

    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var imageReader: ImageReader? = null

    private var backgroundThread: HandlerThread? = null
    private var backgroundHandler: Handler? = null

    private var surfaceTexture: SurfaceTexture? = null
    private var isFrontFacing: Boolean = true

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
        if (textureView.isAvailable) {
            surfaceTexture = textureView.surfaceTexture
            openCamera(textureView.width, textureView.height)
        } else {
            textureView.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                    surfaceTexture = st
                    openCamera(width, height)
                }

                override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {
                    surfaceTexture = st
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

    fun switchCamera(isFront: Boolean) {
        if (this.isFrontFacing == isFront && cameraDevice != null) return
        this.isFrontFacing = isFront
        closeCamera()
        surfaceTexture?.let {
            openCamera(TARGET_INFERENCE_WIDTH, TARGET_INFERENCE_HEIGHT)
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
            TARGET_INFERENCE_WIDTH,
            TARGET_INFERENCE_HEIGHT,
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
                            if (planes.isNotEmpty()) {
                                val yBuffer = planes[0].buffer // DirectByteBuffer
                                onFrameAvailable(yBuffer, image.width, image.height, isFrontFacing)
                            }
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
            st.setDefaultBufferSize(TARGET_INFERENCE_WIDTH, TARGET_INFERENCE_HEIGHT)
            val previewSurface = Surface(st)
            val readerSurface = reader.surface

            val requestBuilder = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                addTarget(previewSurface)
                addTarget(readerSurface)
            }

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
            if (chars.get(CameraCharacteristics.LENS_FACING) == targetFacing) {
                return id
            }
        }
        return cameraManager.cameraIdList.firstOrNull()
    }
}
