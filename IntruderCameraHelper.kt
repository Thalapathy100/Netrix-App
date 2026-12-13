package com.nikhil.netrix

import android.content.Context
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import java.io.File

object IntruderCameraHelper {
    fun captureAndDispatch(context: Context, eventTitle: String) {
        if (context !is LifecycleOwner) {
            AlertDispatcher.dispatchAlert(context, eventTitle, null)
            return
        }
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        cameraProviderFuture.addListener({
            val cameraProvider = cameraProviderFuture.get()
            val imageCapture = ImageCapture.Builder().build()
            val cameraSelector = CameraSelector.DEFAULT_FRONT_CAMERA

            try {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(context, cameraSelector, imageCapture)

                val photoFile = File(context.cacheDir, "netrix_intruder_${System.currentTimeMillis()}.jpg")
                val outputOptions = ImageCapture.OutputFileOptions.Builder(photoFile).build()

                imageCapture.takePicture(
                    outputOptions,
                    ContextCompat.getMainExecutor(context),
                    object : ImageCapture.OnImageSavedCallback {
                        override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                            AlertDispatcher.dispatchAlert(context, eventTitle, photoFile)
                            cameraProvider.unbindAll()
                        }
                        override fun onError(exc: ImageCaptureException) {
                            AlertDispatcher.dispatchAlert(context, eventTitle, null)
                        }
                    }
                )
            } catch (_: Exception) {
                AlertDispatcher.dispatchAlert(context, eventTitle, null)
            }
        }, ContextCompat.getMainExecutor(context))
    }
}
