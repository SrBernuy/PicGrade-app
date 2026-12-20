package com.example.pic_grade.utils

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.OrtSession.SessionOptions
import android.content.Context
import android.graphics.Bitmap
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.exp
import kotlin.math.roundToInt

private val IMAGENET_MEAN = floatArrayOf(0.485f, 0.456f, 0.406f)
private val IMAGENET_STD = floatArrayOf(0.229f, 0.224f, 0.225f)

class PhotoClassifier(private val context: Context) : AutoCloseable {
    private val ortEnv = OrtEnvironment.getEnvironment()
    private val labels = listOf("Apuntes", "Brillo", "Oscuro", "Dedo", "Borrosa")
    private val sessionDelegate = lazy { createSession() }
    private val session by sessionDelegate

    fun load() {
        session
    }

    fun classify(bmp: Bitmap): String =
        preprocess(bmp).use { tensor ->
            session.run(mapOf(session.inputNames.first() to tensor)).use { outs ->
                val positiveProbs = FloatArray(labels.size) { i ->
                    val fb = (outs[i] as OnnxTensor).floatBuffer
                    val logitArr = FloatArray(fb.remaining()).also { fb.get(it) }
                    softmax(logitArr)[0]
                }
                selectLabel(positiveProbs)
            }
        }

    override fun close() {
        if (sessionDelegate.isInitialized()) session.close()
    }

    private fun createSession(): OrtSession {
        val modelName = "my_model_embedded.onnx"
        val modelFile = File(context.filesDir, modelName).also { out ->
            if (!out.exists()) {
                context.assets.open(modelName).use { inp ->
                    FileOutputStream(out).use { outp ->
                        inp.copyTo(outp)
                    }
                }
            }
        }

        return SessionOptions().use { options ->
            options.setIntraOpNumThreads(2)
            ortEnv.createSession(modelFile.absolutePath, options)
        }
    }

    private fun preprocess(image: Bitmap): OnnxTensor {
        val targetW = INPUT_SIZE
        val targetH = INPUT_SIZE
        val shape = longArrayOf(1, 3, targetH.toLong(), targetW.toLong())
        val buf = ByteBuffer.allocateDirect(4 * 3 * targetW * targetH)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()

        val bitmapToProcess = if (image.width != targetW || image.height != targetH) {
            Bitmap.createScaledBitmap(image, targetW, targetH, true)
        } else {
            image
        }

        try {
            val pixels = IntArray(targetW * targetH)
            bitmapToProcess.getPixels(pixels, 0, targetW, 0, 0, targetW, targetH)

            for (c in 0 until 3) {
                for (i in 0 until targetW * targetH) {
                    val x = i % targetW
                    val y = i / targetW
                    val p = pixels[y * targetW + x]
                    val v = when (c) {
                        0 -> ((p shr 16) and 0xFF) / 255f
                        1 -> ((p shr 8) and 0xFF) / 255f
                        else -> (p and 0xFF) / 255f
                    }
                    buf.put((v - IMAGENET_MEAN[c]) / IMAGENET_STD[c])
                }
            }
        } finally {
            if (bitmapToProcess != image) {
                bitmapToProcess.recycle()
            }
        }

        buf.rewind()
        return OnnxTensor.createTensor(ortEnv, buf, shape)
    }

    private fun softmax(logits: FloatArray): FloatArray {
        val max = logits.maxOrNull() ?: 0f
        val exps = logits.map { exp((it - max).toDouble()) }
        val sum = exps.sum()
        return exps.map { (it / sum).toFloat() }.toFloatArray()
    }

    private fun selectLabel(probs: FloatArray): String {
        val brilloUmbral = 0.80f
        val umbral = 0.58f

        val cand = labels.zip(probs.toList()).filter { (lab, pr) ->
            if (lab == "Brillo") pr >= brilloUmbral else pr >= umbral
        }
        if (cand.isEmpty()) return "Buena"
        val chosen = when {
            cand.size == 1 -> cand.first()
            else -> {
                val sinBrillo = cand.filter { it.first != "Brillo" }
                (if (sinBrillo.isNotEmpty()) sinBrillo else cand)
                    .maxByOrNull { it.second }!!
            }
        }
        return "${chosen.first} (${(chosen.second * 100).roundToInt()}%)"
    }

    companion object {
        const val INPUT_SIZE = 428
    }
}
