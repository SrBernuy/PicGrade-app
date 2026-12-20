package com.example.pic_grade.utils
import com.picgrade.feature_duplicates.domain.DuplicateDetector
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import kotlin.math.min
import android.content.ContentValues
import android.content.ContentUris

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
class ImageProcessingWorker(
    private val context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {
    companion object {
        private const val TAG = "ImageProcessingWorker"

        const val KEY_TASK_TYPE = "task_type"
        const val KEY_IMAGE_URI = "image_uri"
        const val KEY_FOLDER_ID = "folder_id"

        const val PROGRESS_CURRENT = "progress_current"
        const val PROGRESS_TOTAL = "progress_total"
        const val PROGRESS_MESSAGE = "progress_message"

        const val TASK_FIND_DUPLICATES = "find_duplicates"
        const val TASK_CLASSIFY_IMAGES = "classify_images"

        private val CLASSIFICATION_CATEGORIES = listOf("Apuntes", "Brillo", "Oscuro", "Dedo", "Borrosa", "Unclassified")

        private const val BATCH_SIZE = 2

        fun scheduleFindDuplicates(context: Context) {
            val workRequest = OneTimeWorkRequestBuilder<ImageProcessingWorker>()
                .setInputData(
                    Data.Builder()
                        .putString(KEY_TASK_TYPE, TASK_FIND_DUPLICATES)
                        .build()
                )
                .build()

            WorkManager.getInstance(context).enqueue(workRequest)
        }

        fun scheduleClassifyImages(context: Context): UUID {
            val workRequest = OneTimeWorkRequestBuilder<ImageProcessingWorker>()
                .setInputData(
                    Data.Builder()
                        .putString(KEY_TASK_TYPE, TASK_CLASSIFY_IMAGES)
                        .build()
                )
                .build()

            WorkManager.getInstance(context).enqueue(workRequest)
            return workRequest.id
        }
    }

    private suspend fun reportProgress(current: Int, total: Int, message: String = "") {
        val progress = workDataOf(
            PROGRESS_CURRENT to current,
            PROGRESS_TOTAL to total,
            PROGRESS_MESSAGE to message
        )
        setProgress(progress)
    }

    override suspend fun doWork(): Result {
        val taskType = inputData.getString(KEY_TASK_TYPE) ?: return Result.failure()

        return try {
            when (taskType) {
                TASK_FIND_DUPLICATES -> findDuplicates()
                TASK_CLASSIFY_IMAGES -> classifyImages()
                else -> {
                    Log.e(TAG, "Unknown task type: $taskType")
                    Result.failure()
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error processing task $taskType", e)
            Result.failure(workDataOf("error" to e.localizedMessage))
        }
    }

    private suspend fun findDuplicates(): Result {
        try {
            val imageUris = getDeviceImages()

            if (imageUris.isEmpty()) {
                Log.d(TAG, "No images found on device")
                return Result.success()
            }

            reportProgress(0, imageUris.size, "Starting duplicate detection...")

            val duplicateDetector = DuplicateDetector(applicationContext)
            val duplicateGroups = duplicateDetector.findDuplicates(imageUris)

            Log.d(TAG, "Found ${duplicateGroups.size} groups of duplicate/similar images")

            saveDuplicateResults(duplicateGroups)

            reportProgress(imageUris.size, imageUris.size, "Duplicate detection complete")

            return Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "Error finding duplicates", e)
            return Result.failure(workDataOf("error" to e.localizedMessage))
        }
    }

    private fun saveDuplicateResults(duplicateGroups: Map<String, List<Uri>>) {
        try {
            val sharedPrefs = applicationContext.getSharedPreferences("image_duplicates", Context.MODE_PRIVATE)
            val editor = sharedPrefs.edit()

            editor.clear()

            for ((groupId, uris) in duplicateGroups) {
                val uriStrings = uris.map { it.toString() }.toSet()
                editor.putStringSet(groupId, uriStrings)
                Log.d(TAG, "Saving duplicate group $groupId with ${uriStrings.size} images")
            }

            val success = editor.commit()
            if (!success) {
                Log.e(TAG, "Failed to commit duplicate results to SharedPreferences")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error saving duplicate results", e)
        }
    }

    private fun cleanupMemory() {
        try {
            System.gc()
            Runtime.getRuntime().gc()
        } catch (e: Exception) {
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private suspend fun classifyImages(): Result = withContext(Dispatchers.IO) {
        val classificationResults = CLASSIFICATION_CATEGORIES
            .associateWith { mutableListOf<Uri>() }
            .toMutableMap()
        val classifier = PhotoClassifier(applicationContext)
        try {
            val maxImages = 30
            val imageUris = getDeviceImages().take(maxImages)

            reportProgress(0, imageUris.size, "Iniciando clasificación (0%)...")

            var processed = 0

            for (batch in imageUris.chunked(BATCH_SIZE)) {
                cleanupMemory()

                val results = coroutineScope {
                    batch.map { uri ->
                        async {
                            var bmp: Bitmap? = null
                            try {
                                val source = ImageDecoder.createSource(applicationContext.contentResolver, uri)

                                val options = ImageDecoder.OnHeaderDecodedListener { decoder, _, _ ->
                                    decoder.setTargetSampleSize(3)
                                    decoder.setMemorySizePolicy(ImageDecoder.MEMORY_POLICY_LOW_RAM)
                                    decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE)
                                }
                                bmp = ImageDecoder.decodeBitmap(source, options)

                                val etiquetaConConf = classifier.classify(bmp)

                                Triple(uri, etiquetaConConf, null)
                            } catch (e: Exception) {
                                Log.e(TAG, "Error classifying image $uri", e)
                                Triple(uri, null, e)
                            } finally {
                                bmp?.recycle()
                                bmp = null
                            }
                        }
                    }.awaitAll()
                }

                results.forEach { (uri, etiqueta, error) ->
                    processed++

                    val categoria = if (error != null || etiqueta == null) {
                        "Unclassified"
                    } else {
                        val rawLabel = etiqueta.substringBefore(" ").lowercase()

                        when (rawLabel) {
                            "apuntes", "apunte" -> "Apuntes"
                            "brillo", "brillante" -> "Brillo"
                            "oscuro", "oscura" -> "Oscuro"
                            "dedo", "dedos" -> "Dedo"
                            "borrosa", "blur" -> "Borrosa"
                            "buena" -> "Unclassified"
                            else -> {
                                Log.w(TAG, "Unknown label: $rawLabel, assigning to Unclassified")
                                "Unclassified"
                            }
                        }
                    }

                    classificationResults[categoria]?.add(uri)

                    moveImageToFolder(uri, categoria)

                    val porcentaje = (processed * 100) / imageUris.size
                    reportProgress(
                        processed,
                        imageUris.size,
                        "Clasificadas $processed de ${imageUris.size} ($porcentaje%)"
                    )
                }

                cleanupMemory()
            }

            saveClassificationResults(classificationResults.mapValues { it.value.toList() })
            reportProgress(imageUris.size, imageUris.size, "Clasificación completa (100%)")

            cleanupMemory()

            Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "Classification error", e)
            Result.failure(workDataOf("error" to e.localizedMessage))
        } finally {
            classifier.close()
        }
    }

    private fun getDeviceImages(): List<Uri> {
        val imageUris = mutableListOf<Uri>()

        try {
            val projection = arrayOf(
                MediaStore.Images.Media._ID
            )

            val sortOrder = "${MediaStore.Images.Media.DATE_MODIFIED} DESC"

            applicationContext.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                null,
                null,
                sortOrder
            )?.use { cursor ->
                val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val totalImages = cursor.count
                Log.d(TAG, "Found $totalImages images on device")

                while (cursor.moveToNext()) {
                    try {
                        val id = cursor.getLong(idColumn)
                        val contentUri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI.buildUpon()
                            .appendPath(id.toString())
                            .build()

                        imageUris.add(contentUri)
                    } catch (e: Exception) {
                        Log.e(TAG, "Error adding image URI", e)
                    }
                }
            } ?: run {
                Log.e(TAG, "Media content query returned null")
            }

            Log.d(TAG, "Successfully loaded ${imageUris.size} image URIs")
        } catch (e: SecurityException) {
            Log.e(TAG, "Security exception accessing media: ${e.localizedMessage}")
        } catch (e: Exception) {
            Log.e(TAG, "Error fetching device images", e)
        }

        return imageUris
    }

    private fun saveClassificationResults(results: Map<String, List<Uri>>) {
        try {
            val sharedPrefs = applicationContext.getSharedPreferences("image_classification", Context.MODE_PRIVATE)
            val folderPrefs = applicationContext.getSharedPreferences("image_folders", Context.MODE_PRIVATE)
            val editor = sharedPrefs.edit()

            editor.clear()

            for ((category, uris) in results) {
                val uriStrings = uris.map { it.toString() }.toSet()
                editor.putStringSet(category, uriStrings)
                Log.d(TAG, "Saving category $category with ${uriStrings.size} images")
            }

            val success = editor.commit()
            if (!success) {
                Log.e(TAG, "Error saving classification results")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error saving classification results", e)
        }
    }

    private fun calculateMD5(file: File): String {
        return try {
            val digest = MessageDigest.getInstance("MD5")
            file.inputStream().use { fis ->
                val buffer = ByteArray(8192)
                var read: Int
                while (fis.read(buffer).also { read = it } > 0) {
                    digest.update(buffer, 0, read)
                }
            }

            val md5Bytes = digest.digest()
            md5Bytes.joinToString("") { "%02x".format(it) }
        } catch (e: Exception) {
            Log.e(TAG, "Error calculating MD5 hash", e)
            ""
        }
    }

    private fun moveImageToFolder(uri: Uri, folderName: String): Boolean {
        try {
            val resolver = applicationContext.contentResolver

            val projection = arrayOf(MediaStore.Images.Media._ID)
            var imageId: Long = -1

            resolver.query(uri, projection, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idIndex = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                    imageId = cursor.getLong(idIndex)
                }
            }

            if (imageId == -1L) {
                Log.e(TAG, "Could not get image ID: $uri")
                return false
            }

            val sharedPrefs = applicationContext.getSharedPreferences("image_folders", Context.MODE_PRIVATE)
            val editor = sharedPrefs.edit()

            editor.putString(imageId.toString(), folderName)

            val folderImages = sharedPrefs.getStringSet(folderName, mutableSetOf()) ?: mutableSetOf()
            val updatedFolderImages = folderImages.toMutableSet().apply {
                add(imageId.toString())
            }
            editor.putStringSet(folderName, updatedFolderImages)

            val success = editor.commit()
            if (!success) {
                Log.e(TAG, "Error saving image-folder association")
                return false
            }

            Log.d(TAG, "Image $imageId assigned to folder $folderName")
            return true
        } catch (e: Exception) {
            Log.e(TAG, "Error assigning image to folder $folderName", e)
            return false
        }
    }
}
