package com.example.pic_grade.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.pytorch.IValue
import org.pytorch.Module
import org.pytorch.torchvision.TensorImageUtils
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlin.math.max

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
class PyTorchClassifier(private val context: Context) {
    companion object {
        private const val TAG = "PyTorchClassifier"
        private const val MODEL_NAME = "L_100_85_94_92_92_optimized.ptl"
        private const val IMAGE_SIZE = 224
        private const val MAX_BITMAP_SIZE = 1024

        private val CATEGORIES = listOf("Apuntes", "Brillo", "Oscuro", "Dedo", "Borrosa")

        private const val THRESHOLD_APUNTES = 0.8f
        private const val THRESHOLD_OSCURO = 0.8f
        private const val THRESHOLD_DEDO = 0.8f
        private const val THRESHOLD_BRILLO = 0.65f
        private const val THRESHOLD_BORROSA = 0.65f
    }

    private var module: Module? = null

    data class ClassificationResult(
        val category: String,
        val confidence: Float,
        val isUnclassified: Boolean = false,
        val allPredictions: Map<String, Float> = emptyMap()
    )

    init {
        try {
            loadModel()
        } catch (e: IOException) {
            Log.e(TAG, "Error loading PyTorch model from assets: ${e.localizedMessage}")
        } catch (e: Exception) {
            Log.e(TAG, "Unexpected error loading model: ${e.localizedMessage}")
        }
    }

    private fun loadModel() {
        val modelFile = File(context.filesDir, MODEL_NAME)

        if (!modelFile.exists()) {
            try {
                context.assets.open("models/$MODEL_NAME").use { inputStream ->
                    FileOutputStream(modelFile).use { outputStream ->
                        inputStream.copyTo(outputStream)
                    }
                }
            } catch (e: IOException) {
                throw IOException("Failed to copy model from assets: ${e.localizedMessage}")
            }
        }

        try {
            module = Module.load(modelFile.absolutePath)
            Log.d(TAG, "PyTorch model loaded successfully")
        } catch (e: Exception) {
            throw RuntimeException("Failed to load PyTorch model: ${e.localizedMessage}")
        }
    }

    private fun decodeBitmapFromUri(uri: Uri): Bitmap? {
        return try {
            val options = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }

            context.contentResolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input, null, options)
            }

            options.apply {
                inJustDecodeBounds = false
                inSampleSize = calculateInSampleSize(options.outWidth, options.outHeight)
            }

            context.contentResolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input, null, options)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error decoding bitmap: ${e.localizedMessage}")
            null
        }
    }

    private fun calculateInSampleSize(width: Int, height: Int): Int {
        var inSampleSize = 1

        if (width > MAX_BITMAP_SIZE || height > MAX_BITMAP_SIZE) {
            val halfWidth = width / 2
            val halfHeight = height / 2

            while ((halfWidth / inSampleSize) >= MAX_BITMAP_SIZE ||
                   (halfHeight / inSampleSize) >= MAX_BITMAP_SIZE) {
                inSampleSize *= 2
            }
        }

        return inSampleSize
    }

    suspend fun classify(uri: Uri): ClassificationResult = withContext(Dispatchers.IO) {
        try {
            if (module == null) {
                try {
                    loadModel()
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to load model for classification: ${e.localizedMessage}")
                    return@withContext ClassificationResult("Unclassified", 0f, true)
                }
            }

            val bitmap = decodeBitmapFromUri(uri)

            if (bitmap == null) {
                Log.e(TAG, "Failed to decode bitmap from URI: $uri")
                return@withContext ClassificationResult("Unclassified", 0f, true)
            }

            val resizedBitmap = Bitmap.createScaledBitmap(bitmap, IMAGE_SIZE, IMAGE_SIZE, true)
            if (bitmap != resizedBitmap) {
                bitmap.recycle()
            }

            try {
                val inputTensor = TensorImageUtils.bitmapToFloat32Tensor(
                    resizedBitmap,
                    floatArrayOf(0.485f, 0.456f, 0.406f),
                    floatArrayOf(0.229f, 0.224f, 0.225f)
                )

                val outputTensor = module?.forward(IValue.from(inputTensor))?.toTensor()

                val scores = outputTensor?.dataAsFloatArray ?: floatArrayOf()

                val predictions = HashMap<String, Float>()

                predictions["Apuntes"] = if (scores.size > 0) scores[0] else 0f
                predictions["Brillo"] = if (scores.size > 1) scores[1] else 0f
                predictions["Oscuro"] = if (scores.size > 2) scores[2] else 0f
                predictions["Dedo"] = if (scores.size > 3) scores[3] else 0f
                predictions["Borrosa"] = if (scores.size > 4) scores[4] else 0f

                val logMessage = predictions.entries.joinToString(", ") { "${it.key}: ${it.value * 100}%" }
                Log.d(TAG, "Predictions for ${uri.lastPathSegment}: $logMessage")

                val validPredictions = mutableMapOf<String, Float>()

                if (predictions["Apuntes"] ?: 0f >= THRESHOLD_APUNTES) {
                    validPredictions["Apuntes"] = predictions["Apuntes"] ?: 0f
                }

                if (predictions["Oscuro"] ?: 0f >= THRESHOLD_OSCURO) {
                    validPredictions["Oscuro"] = predictions["Oscuro"] ?: 0f
                }

                if (predictions["Dedo"] ?: 0f >= THRESHOLD_DEDO) {
                    validPredictions["Dedo"] = predictions["Dedo"] ?: 0f
                }

                if (predictions["Brillo"] ?: 0f >= THRESHOLD_BRILLO) {
                    validPredictions["Brillo"] = predictions["Brillo"] ?: 0f
                }

                if (predictions["Borrosa"] ?: 0f >= THRESHOLD_BORROSA) {
                    validPredictions["Borrosa"] = predictions["Borrosa"] ?: 0f
                }

                resizedBitmap.recycle()

                if (validPredictions.isEmpty()) {
                    return@withContext ClassificationResult(
                        "Unclassified",
                        0f,
                        true,
                        predictions.mapValues { it.value * 100 }
                    )
                }

                val topCategory = validPredictions.maxByOrNull { it.value }!!

                return@withContext ClassificationResult(
                    topCategory.key,
                    topCategory.value * 100,
                    false,
                    predictions.mapValues { it.value * 100 }
                )
            } catch (e: Exception) {
                resizedBitmap.recycle()
                throw e
            }
        } catch (e: OutOfMemoryError) {
            Log.e(TAG, "Out of memory error during classification: ${e.localizedMessage}")
            return@withContext ClassificationResult("Unclassified", 0f, true)
        } catch (e: Exception) {
            Log.e(TAG, "Error classifying image: ${e.localizedMessage}", e)
            return@withContext ClassificationResult("Unclassified", 0f, true)
        }
    }
}
