package com.picgrade.feature_duplicates.domain

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.compose.ui.graphics.Color
import androidx.core.graphics.drawable.toBitmap
import coil.ImageLoader
import coil.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

class DuplicateDetector(private val context: Context) {
    companion object {
        private const val TAG = "DuplicateDetector"
        private const val THUMBNAIL_SIZE = 64
        private const val SIMILARITY_THRESHOLD = 0.999
    }

    private val imageLoader = ImageLoader.Builder(context)
        .crossfade(false)
        .build()

    suspend fun findDuplicates(imageUris: List<Uri>): Map<String, List<Uri>> = withContext(Dispatchers.IO) {
        val result = mutableMapOf<String, List<Uri>>()
        if (imageUris.isEmpty()) return@withContext result

        try {
            val imageVectors = mutableMapOf<Uri, FloatArray>()
            val thumbs = mutableMapOf<Uri, Bitmap>()

            coroutineScope {
                val deferredFeatures = imageUris.map { uri ->
                    async {
                        try {
                            val thumb = loadThumbnail(uri)
                            if (thumb != null) {
                                thumbs[uri] = thumb
                                val vector = extractFeatureVector(thumb)
                                imageVectors[uri] = vector
                            }
                        } catch (e: Exception) {
                            Log.e(TAG, "Error processing image: $uri", e)
                        }
                    }
                }
                deferredFeatures.awaitAll()
            }

            val processed = mutableSetOf<Uri>()
            val duplicateSets = mutableListOf<List<Uri>>()

            for (uri in imageVectors.keys) {
                if (uri in processed) continue

                val similarImages = mutableListOf(uri)
                val baseVector = imageVectors[uri] ?: continue

                for (otherUri in imageVectors.keys) {
                    if (uri == otherUri || otherUri in processed) continue

                    val otherVector = imageVectors[otherUri] ?: continue
                    val similarity = calculateCosineSimilarity(baseVector, otherVector)

                    if (similarity >= SIMILARITY_THRESHOLD) {
                        similarImages.add(otherUri)
                    }
                }

                if (similarImages.size > 1) {
                    duplicateSets.add(similarImages)
                    processed.addAll(similarImages)
                }
            }

            duplicateSets.forEachIndexed { index, uris ->
                result["duplicate_group_$index"] = uris
            }

            thumbs.values.forEach { it.recycle() }

            Log.d(TAG, "Found ${result.size} groups of similar images")
        } catch (e: Exception) {
            Log.e(TAG, "Error finding duplicates", e)
        }

        return@withContext result
    }

    private suspend fun loadThumbnail(uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
        try {
            val request = ImageRequest.Builder(context)
                .data(uri)
                .size(THUMBNAIL_SIZE)
                .allowHardware(false)
                .build()

            val result = imageLoader.execute(request)
            result.drawable?.toBitmap()
        } catch (e: Exception) {
            Log.e(TAG, "Error loading thumbnail: $uri", e)
            null
        }
    }

    private fun extractFeatureVector(bitmap: Bitmap): FloatArray {
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)

        val gridSize = 4
        val regionWidth = width / gridSize
        val regionHeight = height / gridSize

        val vectorSize = 24 + 16
        val vector = FloatArray(vectorSize)

        val colorBins = 8
        val histogram = IntArray(colorBins * 3)

        for (pixel in pixels) {
            val r = (pixel shr 16) and 0xFF
            val g = (pixel shr 8) and 0xFF
            val b = pixel and 0xFF

            val rBin = (r * colorBins) / 256
            val gBin = (g * colorBins) / 256
            val bBin = (b * colorBins) / 256

            histogram[rBin]++
            histogram[colorBins + gBin]++
            histogram[2 * colorBins + bBin]++
        }

        val pixelCount = width * height.toFloat()
        for (i in histogram.indices) {
            vector[i] = histogram[i] / pixelCount
        }

        var vectorIndex = histogram.size

        for (gridY in 0 until gridSize) {
            for (gridX in 0 until gridSize) {
                var edgeIntensity = 0f

                val startX = gridX * regionWidth
                val startY = gridY * regionHeight
                val endX = (gridX + 1) * regionWidth.coerceAtMost(width)
                val endY = (gridY + 1) * regionHeight.coerceAtMost(height)

                for (y in startY until endY) {
                    for (x in startX until endX) {
                        if (x + 1 < width && y + 1 < height) {
                            val idx = y * width + x
                            val rightIdx = y * width + (x + 1)
                            val bottomIdx = (y + 1) * width + x

                            val pixel = pixels[idx]
                            val rightPixel = pixels[rightIdx]
                            val bottomPixel = pixels[bottomIdx]

                            val horizGradient = colorDifference(pixel, rightPixel)
                            val vertGradient = colorDifference(pixel, bottomPixel)

                            edgeIntensity += horizGradient + vertGradient
                        }
                    }
                }

                val regionSize = (endX - startX) * (endY - startY).toFloat()
                vector[vectorIndex++] = edgeIntensity / regionSize
            }
        }

        return vector
    }

    private fun colorDifference(pixel1: Int, pixel2: Int): Float {
        val r1 = (pixel1 shr 16) and 0xFF
        val g1 = (pixel1 shr 8) and 0xFF
        val b1 = pixel1 and 0xFF

        val r2 = (pixel2 shr 16) and 0xFF
        val g2 = (pixel2 shr 8) and 0xFF
        val b2 = pixel2 and 0xFF

        return (abs(r1 - r2) + abs(g1 - g2) + abs(b1 - b2)) / 765f
    }

    private fun calculateCosineSimilarity(vector1: FloatArray, vector2: FloatArray): Float {
        if (vector1.size != vector2.size) return 0f

        var dotProduct = 0f
        var norm1 = 0f
        var norm2 = 0f

        for (i in vector1.indices) {
            dotProduct += vector1[i] * vector2[i]
            norm1 += vector1[i] * vector1[i]
            norm2 += vector2[i] * vector2[i]
        }

        return if (norm1 > 0 && norm2 > 0) {
            dotProduct / (sqrt(norm1) * sqrt(norm2))
        } else {
            0f
        }
    }
}
