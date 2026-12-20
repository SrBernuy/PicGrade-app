package com.example.pic_grade.ui.upscaler

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.util.Log
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

class ESRGANModel(private val context: Context, private val modelPath: String) {
    companion object {
        private const val TAG = "ESRGANModel"

        const val MODEL_LITE = "models/esrgan_lite.onnx"

        const val MODEL_PRO = "models/realesr-general-x4v3.onnx"

        const val SCALE_FACTOR = 4

        const val INPUT_SIZE = 128
    }

    private var ortEnvironment: OrtEnvironment? = null
    private var ortSession: OrtSession? = null
    private var inputName: String? = null
    private var outputName: String? = null

    init {
        try {
            ortEnvironment = OrtEnvironment.getEnvironment()

            val modelFile = loadModelFileFromAssets(context, modelPath)

            val sessionOptions = OrtSession.SessionOptions()
            sessionOptions.setIntraOpNumThreads(4)

            try {
                sessionOptions.addCPU(false)
                Log.d(TAG, "Using optimized CPU for ONNX")
            } catch (e: Exception) {
                Log.d(TAG, "Could not configure acceleration: ${e.message}")
            }

            ortSession = ortEnvironment?.createSession(modelFile.absolutePath, sessionOptions)

            inputName = ortSession?.inputNames?.iterator()?.next()
            outputName = ortSession?.outputNames?.iterator()?.next()

            Log.d(TAG, "ONNX model $modelPath initialized successfully")
            Log.d(TAG, "Input name: $inputName, output name: $outputName")
        } catch (e: Exception) {
            Log.e(TAG, "Error initializing ONNX model $modelPath: ${e.message}")
            e.printStackTrace()
        }
    }

    @Throws(IOException::class)
    private fun loadModelFileFromAssets(context: Context, modelPath: String): File {
        val assetManager = context.assets
        val outputFile = File(context.cacheDir, "model_${modelPath.hashCode()}.onnx")

        try {
            if (outputFile.exists() &&
                System.currentTimeMillis() - outputFile.lastModified() < 24 * 60 * 60 * 1000) {
                Log.d(TAG, "Using cached model: ${outputFile.name}")
                return outputFile
            }

            assetManager.open(modelPath).use { inputStream ->
                FileOutputStream(outputFile).use { outputStream ->
                    val buffer = ByteArray(8192)
                    var read: Int
                    while (inputStream.read(buffer).also { read = it } != -1) {
                        outputStream.write(buffer, 0, read)
                    }
                }
            }
            Log.d(TAG, "Model copied from assets to cache: ${outputFile.name}")
            return outputFile
        } catch (e: IOException) {
            Log.e(TAG, "Error copying model from assets: ${e.message}")
            throw e
        }
    }

    fun upscale(inputBitmap: Bitmap): Bitmap {
        try {
            if (ortEnvironment == null || ortSession == null || inputName == null || outputName == null) {
                Log.e(TAG, "ONNX model not initialized")
                return fallbackUpscale(inputBitmap)
            }

            val normalizedInput = preprocessImage(inputBitmap)

            val resizedInput = Bitmap.createScaledBitmap(normalizedInput, INPUT_SIZE, INPUT_SIZE, true)

            Log.d(TAG, "Preprocessed image: ${resizedInput.width}x${resizedInput.height}")

            val floatBuffer = bitmapToFloatBuffer(resizedInput)

            val shape = longArrayOf(1, 3, INPUT_SIZE.toLong(), INPUT_SIZE.toLong())
            val inputTensor = OnnxTensor.createTensor(ortEnvironment!!, floatBuffer, shape)

            val inputs = mapOf(inputName!! to inputTensor)

            Log.d(TAG, "Running ONNX inference with input shape $shape")
            val startTime = System.currentTimeMillis()
            val results = ortSession!!.run(inputs)
            val endTime = System.currentTimeMillis()
            Log.d(TAG, "ONNX inference completed in ${endTime - startTime}ms")

            val outputTensor = results.get(outputName!!).get() as OnnxTensor

            val outputShape = outputTensor.info.shape
            Log.d(TAG, "Output dimensions: ${outputShape.contentToString()}")

            val outputWidth = INPUT_SIZE * SCALE_FACTOR
            val outputHeight = INPUT_SIZE * SCALE_FACTOR

            val outputBitmap = outputTensorToBitmap(outputTensor, outputWidth, outputHeight)

            inputTensor.close()
            results.close()

            if (normalizedInput != inputBitmap) {
                normalizedInput.recycle()
            }
            if (resizedInput != normalizedInput && resizedInput != inputBitmap) {
                resizedInput.recycle()
            }

            val finalWidth = inputBitmap.width * SCALE_FACTOR
            val finalHeight = inputBitmap.height * SCALE_FACTOR

            val finalBitmap = Bitmap.createScaledBitmap(outputBitmap, finalWidth, finalHeight, true)

            if (finalBitmap != outputBitmap) {
                outputBitmap.recycle()
            }

            return finalBitmap
        } catch (e: Exception) {
            Log.e(TAG, "Error during ONNX upscaling: ${e.message}")
            e.printStackTrace()
            return fallbackUpscale(inputBitmap)
        }
    }

    private fun bitmapToFloatBuffer(bitmap: Bitmap): FloatBuffer {
        val width = bitmap.width
        val height = bitmap.height

        val floatBuffer = FloatBuffer.allocate(3 * height * width)

        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)

        val red = FloatArray(height * width)
        val green = FloatArray(height * width)
        val blue = FloatArray(height * width)

        for (i in 0 until height * width) {
            val pixel = pixels[i]

            red[i] = ((pixel shr 16) and 0xFF) / 255.0f
            green[i] = ((pixel shr 8) and 0xFF) / 255.0f
            blue[i] = (pixel and 0xFF) / 255.0f
        }

        floatBuffer.put(red)
        floatBuffer.put(green)
        floatBuffer.put(blue)

        floatBuffer.rewind()

        return floatBuffer
    }

    private fun outputTensorToBitmap(outputTensor: OnnxTensor, width: Int, height: Int): Bitmap {
        try {
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)

            val outputData = outputTensor.value as Array<*>

            val outputChannels = outputData[0] as Array<*>

            val redChannel = (outputChannels[0] as Array<*>).map { row -> (row as FloatArray).map { it } }
            val greenChannel = (outputChannels[1] as Array<*>).map { row -> (row as FloatArray).map { it } }
            val blueChannel = (outputChannels[2] as Array<*>).map { row -> (row as FloatArray).map { it } }

            val pixels = IntArray(width * height)

            for (y in 0 until height) {
                for (x in 0 until width) {
                    val r = (redChannel[y][x] * 255).toInt().coerceIn(0, 255)
                    val g = (greenChannel[y][x] * 255).toInt().coerceIn(0, 255)
                    val b = (blueChannel[y][x] * 255).toInt().coerceIn(0, 255)

                    pixels[y * width + x] = Color.argb(255, r, g, b)
                }
            }

            bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
            return bitmap
        } catch (e: Exception) {
            Log.e(TAG, "Error converting tensor to bitmap: ${e.message}")
            e.printStackTrace()

            return try {
                convertOutputTensorAlternative(outputTensor, width, height)
            } catch (e2: Exception) {
                Log.e(TAG, "Error in alternative method: ${e2.message}")

                val errorBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                errorBitmap.eraseColor(Color.RED)
                errorBitmap
            }
        }
    }

    private fun convertOutputTensorAlternative(outputTensor: OnnxTensor, width: Int, height: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)

        val elementCount = outputTensor.info.shape.fold(1L) { acc, dim -> acc * dim }
        val buffer = ByteBuffer.allocate((elementCount * 4).toInt())
        buffer.order(ByteOrder.nativeOrder())
        val floatBuffer = buffer.asFloatBuffer()

        when (val value = outputTensor.value) {
            is Array<*> -> {
                val data = value[0] as Array<*>
                for (c in 0 until 3) {
                    for (h in 0 until height) {
                        for (w in 0 until width) {
                            val channelData = data[c] as Array<*>
                            val rowData = channelData[h] as FloatArray
                            floatBuffer.put(rowData[w])
                        }
                    }
                }
            }
            is FloatBuffer -> {
                floatBuffer.put(value)
                floatBuffer.rewind()
            }
            else -> {
                throw IllegalArgumentException("Unsupported tensor type: ${value.javaClass}")
            }
        }

        floatBuffer.rewind()

        val pixels = IntArray(width * height)
        for (i in 0 until height) {
            for (j in 0 until width) {
                val idx = i * width + j
                val r = (floatBuffer.get(idx) * 255).toInt().coerceIn(0, 255)
                val g = (floatBuffer.get(idx + width * height) * 255).toInt().coerceIn(0, 255)
                val b = (floatBuffer.get(idx + 2 * width * height) * 255).toInt().coerceIn(0, 255)

                pixels[i * width + j] = Color.argb(255, r, g, b)
            }
        }

        bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
        return bitmap
    }

    private fun fallbackUpscale(inputBitmap: Bitmap): Bitmap {
        Log.d(TAG, "Using fallback upscaling method")
        return try {
            Bitmap.createScaledBitmap(
                inputBitmap,
                inputBitmap.width * SCALE_FACTOR,
                inputBitmap.height * SCALE_FACTOR,
                true
            )
        } catch (e: Exception) {
            Log.e(TAG, "Error in fallback scaling: ${e.message}")

            inputBitmap.copy(inputBitmap.config ?: Bitmap.Config.ARGB_8888, true)
        }
    }

    private fun preprocessImage(bitmap: Bitmap): Bitmap {
        if (bitmap.isRecycled) {
            Log.e(TAG, "Recycled bitmap detected, creating a new one")
            return Bitmap.createBitmap(INPUT_SIZE, INPUT_SIZE, Bitmap.Config.ARGB_8888)
        }

        if (bitmap.config == Bitmap.Config.ARGB_8888 && !bitmap.hasAlpha()) {
            return bitmap
        }

        val normalizedBitmap = try {
            Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        } catch (e: Exception) {
            Log.e(TAG, "Error creating new bitmap: ${e.message}")
            return bitmap
        }

        try {
            val canvas = Canvas(normalizedBitmap)
            if (bitmap.hasAlpha()) {
                canvas.drawColor(Color.WHITE)
            }
            canvas.drawBitmap(bitmap, 0f, 0f, null)

            Log.d(TAG, "Image converted from ${bitmap.config} to ARGB_8888")
            return normalizedBitmap
        } catch (e: Exception) {
            Log.e(TAG, "Error normalizing bitmap: ${e.message}")
            normalizedBitmap.recycle()
            return bitmap
        }
    }

    fun close() {
        try {
            ortSession?.close()
            ortEnvironment?.close()
            Log.d(TAG, "ONNX resources released")
        } catch (e: Exception) {
            Log.e(TAG, "Error releasing ONNX resources: ${e.message}")
        }
    }
}
