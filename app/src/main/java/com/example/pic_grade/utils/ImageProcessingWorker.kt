package com.example.pic_grade.utils
import com.picgrade.feature_duplicates.domain.DuplicateDetector
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.pic_grade.data.ImageFolderStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit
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

        const val TASK_FIND_DUPLICATES = "find_duplicates"
        const val TASK_CLASSIFY_IMAGES = "classify_images"

        private val CLASSIFICATION_CATEGORIES = listOf("Apuntes", "Brillo", "Oscuro", "Dedo", "Borrosa")
        private const val UNCLASSIFIED = "Unclassified"

        private const val BATCH_SIZE = 2
        private const val MANUAL_BATCH_LIMIT = 100
        private const val MAX_RUN_MILLIS = 8 * 60 * 1000L

        private const val KEY_MAX_IMAGES = "max_images"
        const val RESULT_REMAINING = "remaining"

        private const val MANUAL_WORK = "classify_images"
        private const val BACKGROUND_WORK = "classify_gallery_in_background"

        private val classificationMutex = Mutex()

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
                        .putInt(KEY_MAX_IMAGES, MANUAL_BATCH_LIMIT)
                        .build()
                )
                .build()

            WorkManager.getInstance(context)
                .enqueueUniqueWork(MANUAL_WORK, ExistingWorkPolicy.REPLACE, workRequest)
            return workRequest.id
        }

        fun scheduleBackgroundClassification(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiresCharging(true)
                .setRequiresDeviceIdle(true)
                .build()

            val workRequest = PeriodicWorkRequestBuilder<ImageProcessingWorker>(15, TimeUnit.MINUTES)
                .setInputData(workDataOf(KEY_TASK_TYPE to TASK_CLASSIFY_IMAGES))
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(BACKGROUND_WORK, ExistingPeriodicWorkPolicy.UPDATE, workRequest)
        }
    }

    private suspend fun reportProgress(current: Int, total: Int) {
        val progress = workDataOf(
            PROGRESS_CURRENT to current,
            PROGRESS_TOTAL to total
        )
        setProgress(progress)
    }

    override suspend fun doWork(): Result {
        val taskType = inputData.getString(KEY_TASK_TYPE) ?: return Result.failure()

        return try {
            when (taskType) {
                TASK_FIND_DUPLICATES -> findDuplicates()
                TASK_CLASSIFY_IMAGES -> classifyImages(inputData.getInt(KEY_MAX_IMAGES, Int.MAX_VALUE))
                else -> {
                    Log.e(TAG, "Unknown task type: $taskType")
                    Result.failure()
                }
            }
        } catch (e: CancellationException) {
            throw e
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

            reportProgress(0, imageUris.size)

            val duplicateDetector = DuplicateDetector(applicationContext)
            val duplicateGroups = duplicateDetector.findDuplicates(imageUris)

            Log.d(TAG, "Found ${duplicateGroups.size} groups of duplicate/similar images")

            saveDuplicateResults(duplicateGroups)

            reportProgress(imageUris.size, imageUris.size)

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

    private suspend fun classifyImages(maxImages: Int): Result = classificationMutex.withLock {
        withContext(Dispatchers.IO) {
            val store = ImageFolderStore(applicationContext)
            val pending = store.pendingImages(getDeviceImages().map { ContentUris.parseId(it) })
            val target = pending.take(maxImages)
            var processed = 0

            if (target.isNotEmpty()) {
                val deadline = SystemClock.elapsedRealtime() + MAX_RUN_MILLIS
                reportProgress(0, target.size)

                PhotoClassifier(applicationContext).use { classifier ->
                    classifier.load()

                    for (batch in target.chunked(BATCH_SIZE)) {
                        if (SystemClock.elapsedRealtime() >= deadline) break
                        cleanupMemory()

                        val results = coroutineScope {
                            batch.map { id -> async { classifyImage(classifier, id)?.let { id to it } } }.awaitAll()
                        }
                        store.saveClassification(results.filterNotNull().toMap())

                        processed += batch.size
                        reportProgress(processed, target.size)
                    }
                }
                cleanupMemory()
            }

            Result.success(workDataOf(RESULT_REMAINING to pending.size - processed))
        }
    }

    private fun classifyImage(classifier: PhotoClassifier, imageId: Long): String? {
        val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, imageId)
        var bitmap: Bitmap? = null
        return try {
            val source = ImageDecoder.createSource(applicationContext.contentResolver, uri)
            bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val shortSide = minOf(info.size.width, info.size.height)
                decoder.setTargetSampleSize((shortSide / PhotoClassifier.INPUT_SIZE).coerceAtLeast(1))
                decoder.setMemorySizePolicy(ImageDecoder.MEMORY_POLICY_LOW_RAM)
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE)
            }

            val label = classifier.classify(bitmap).substringBefore(" ")
            if (label in CLASSIFICATION_CATEGORIES) label else UNCLASSIFIED
        } catch (e: FileNotFoundException) {
            Log.w(TAG, "Image no longer available: $uri")
            null
        } catch (e: SecurityException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Error classifying image $uri", e)
            UNCLASSIFIED
        } finally {
            bitmap?.recycle()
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
}
