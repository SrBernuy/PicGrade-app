package com.example.pic_grade.data

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Collections
import java.util.concurrent.atomic.AtomicBoolean

class ImageRepository(private val context: Context) {
    companion object {
        private const val TAG = "ImageRepository"
        private const val PREFS_NAME = "image_classification"
        private const val HOME_IMAGES_KEY = "home_images"

        private val CLASSIFICATION_CATEGORIES = listOf(
            "Apuntes", "Brillo", "Oscuro", "Dedo", "Borrosa"
        )

        @Volatile
        private var INSTANCE: ImageRepository? = null

        fun getInstance(context: Context): ImageRepository {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: ImageRepository(context.applicationContext).also { INSTANCE = it }
            }
        }
    }

    private val _folderImages = MutableStateFlow<Map<String, List<Uri>>>(emptyMap())
    val folderImages: StateFlow<Map<String, List<Uri>>> = _folderImages.asStateFlow()

    private val _homeImages = MutableStateFlow<List<Uri>>(emptyList())
    val homeImages: StateFlow<List<Uri>> = _homeImages.asStateFlow()

    private val _imagesFlow = MutableStateFlow<List<Uri>>(emptyList())
    val imagesFlow: StateFlow<List<Uri>> = _imagesFlow.asStateFlow()

    private val deletionQueue = Collections.synchronizedList(mutableListOf<Uri>())
    private val deletionScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val deletionInProgress = AtomicBoolean(false)

    private val recentlyDeleted = Collections.synchronizedSet(LinkedHashSet<String>().apply {
        object : LinkedHashMap<String, Boolean>(100, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?): Boolean {
                return size > 100
            }
        }
    })

    init {
        deletionScope.launch(Dispatchers.IO) {
            loadFolderImages()
        }

        startDeletionProcessor()
    }

    suspend fun loadFolderImages() = withContext(Dispatchers.IO) {
        try {
            val folderPrefs = context.getSharedPreferences("image_folders", Context.MODE_PRIVATE)
            val classificationPrefs = context.getSharedPreferences("image_classification", Context.MODE_PRIVATE)

            val tempFolderImages = mutableMapOf<String, MutableList<Uri>>()

            val allCategories = CLASSIFICATION_CATEGORIES + "Unclassified"

            for (category in allCategories) {
                val imageIds = folderPrefs.getStringSet(category, emptySet()) ?: emptySet()
                val folderImageList = mutableListOf<Uri>()

                for (imageId in imageIds) {
                    try {
                        val id = imageId.toLong()
                        val contentUri = ContentUris.withAppendedId(
                            MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)

                        if (doesImageExist(contentUri)) {
                            folderImageList.add(contentUri)
                        } else {
                            val editor = folderPrefs.edit()
                            val updatedSet = folderPrefs.getStringSet(category, emptySet())?.toMutableSet()
                            updatedSet?.remove(imageId)
                            editor.putStringSet(category, updatedSet)
                            editor.remove(imageId)
                            editor.apply()
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "Error converting ID to URI: $imageId", e)
                    }
                }

                if (folderImageList.isNotEmpty()) {
                    tempFolderImages[category] = folderImageList
                }
            }

            _folderImages.value = tempFolderImages

            loadHomeImages()

            Log.d(TAG, "Loaded ${tempFolderImages.size} folders with images")
        } catch (e: Exception) {
            Log.e(TAG, "Error loading folder images", e)
        }
    }

    private fun doesImageExist(uri: Uri): Boolean {
        return try {
            context.contentResolver.query(uri, arrayOf(MediaStore.Images.Media._ID),
                null, null, null)?.use { cursor ->
                cursor.count > 0
            } ?: false
        } catch (e: Exception) {
            false
        }
    }

    suspend fun sendImagesToHome(folderName: String) = withContext(Dispatchers.IO) {
        try {
            val folderPrefs = context.getSharedPreferences("image_folders", Context.MODE_PRIVATE)
            val editor = folderPrefs.edit()

            val imageIds = folderPrefs.getStringSet(folderName, emptySet()) ?: emptySet()
            if (imageIds.isEmpty()) return@withContext

            val homeFolder = "Unclassified"
            val homeImages = folderPrefs.getStringSet(homeFolder, emptySet())?.toMutableSet() ?: mutableSetOf()

            for (imageId in imageIds) {
                editor.putString(imageId, homeFolder)

                homeImages.add(imageId)
            }

            editor.putStringSet(homeFolder, homeImages)

            editor.putStringSet(folderName, emptySet())

            editor.apply()

            val sharedPrefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val homeUriStrings = sharedPrefs.getStringSet(HOME_IMAGES_KEY, emptySet())?.toMutableSet() ?: mutableSetOf()

            val newUriStrings = imageIds.map { id ->
                ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id.toLong()).toString()
            }

            homeUriStrings.addAll(newUriStrings)

            sharedPrefs.edit().putStringSet(HOME_IMAGES_KEY, homeUriStrings).apply()

            loadFolderImages()
            loadHomeImages()

            Log.d(TAG, "Sent ${imageIds.size} images from $folderName to home")
        } catch (e: Exception) {
            Log.e(TAG, "Error sending images to Home", e)
        }
    }

    private fun startDeletionProcessor() {
        deletionScope.launch {
            while (true) {
                if (deletionQueue.isNotEmpty() && !deletionInProgress.get()) {
                    try {
                        deletionInProgress.set(true)

                        val uriToDelete = deletionQueue.removeAt(0)

                        if (recentlyDeleted.contains(uriToDelete.toString())) {
                            Log.d(TAG, "Skipping recently deleted image: $uriToDelete")
                            continue
                        }

                        try {
                            val fileSize = performDeletion(uriToDelete)
                            Log.d(TAG, "Background deletion successful: $uriToDelete, size: $fileSize")

                            recentlyDeleted.add(uriToDelete.toString())
                        } catch (e: Exception) {
                            Log.e(TAG, "Background deletion failed: ${e.message}")
                        }

                        delay(50)
                    } finally {
                        deletionInProgress.set(false)
                    }
                } else {
                    delay(100)
                }
            }
        }
    }

    private fun loadHomeImages() {
        val sharedPrefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val uriStrings = sharedPrefs.getStringSet(HOME_IMAGES_KEY, emptySet()) ?: emptySet()
        _homeImages.update { uriStrings.map { Uri.parse(it) } }
        Log.d(TAG, "Loaded ${_homeImages.value.size} images for home")
    }

    fun removeImageFromHome(uri: Uri) {
        val sharedPrefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val homeUriStrings = sharedPrefs.getStringSet(HOME_IMAGES_KEY, emptySet())?.toMutableSet()
            ?: return

        homeUriStrings.remove(uri.toString())

        val editor = sharedPrefs.edit()
        editor.putStringSet(HOME_IMAGES_KEY, homeUriStrings)
        editor.apply()

        _homeImages.update { homeUriStrings.map { Uri.parse(it) } }
        Log.d(TAG, "Removed image from home: $uri")
    }

    suspend fun getFileSize(uri: Uri): Long = withContext(Dispatchers.IO) {
        try {
            var fileSize = 0L
            context.contentResolver.query(
                uri,
                arrayOf(MediaStore.Images.Media.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val sizeIndex = cursor.getColumnIndex(MediaStore.Images.Media.SIZE)
                    if (sizeIndex != -1) {
                        fileSize = cursor.getLong(sizeIndex)
                    }
                }
            }
            return@withContext fileSize
        } catch (e: Exception) {
            Log.e(TAG, "Error getting file size", e)
            return@withContext 0L
        }
    }

    fun queueImageForDeletion(imageUri: Uri) {
        removeImageFromHome(imageUri)

        deletionQueue.add(imageUri)

        Log.d(TAG, "Image queued for deletion: $imageUri")
    }

    private suspend fun performDeletion(imageUri: Uri): Long = withContext(Dispatchers.IO) {
        try {
            val fileSize = getFileSize(imageUri)
            Log.d(TAG, "Starting deletion for URI: $imageUri with size: $fileSize")

            var success = false

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                try {
                    val deletedRows = context.contentResolver.delete(imageUri, null, null)
                    success = deletedRows > 0

                    if (success) {
                        Log.d(TAG, "Successfully deleted image via ContentResolver: $imageUri")
                        updateSpaceFreed(fileSize)
                        return@withContext fileSize
                    } else {
                        Log.e(TAG, "ContentResolver delete returned 0 rows: $imageUri")
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error with ContentResolver delete: ${e.message}")
                }
            }

            if (!success) {
                try {
                    val path = getPathFromUri(imageUri)
                    if (path != null) {
                        val file = File(path)
                        if (file.exists()) {
                            success = file.delete()

                            if (success) {
                                Log.d(TAG, "Successfully deleted file directly: $path")

                                try {
                                    context.contentResolver.delete(
                                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                                        "${MediaStore.Images.Media.DATA} = ?",
                                        arrayOf(path)
                                    )
                                } catch (e: Exception) {
                                    Log.e(TAG, "Error notifying MediaStore after direct file deletion: ${e.message}")
                                }

                                updateSpaceFreed(fileSize)
                                return@withContext fileSize
                            } else {
                                Log.e(TAG, "File.delete() failed for: $path")
                            }
                        } else {
                            Log.e(TAG, "File does not exist: $path")
                        }
                    } else {
                        Log.e(TAG, "Could not get file path from URI: $imageUri")
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error with direct file deletion: ${e.message}")
                }
            }

            if (!success && imageUri.scheme.equals("file", ignoreCase = true)) {
                try {
                    val path = imageUri.path
                    if (path != null) {
                        context.contentResolver.query(
                            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                            arrayOf(MediaStore.Images.Media._ID),
                            "${MediaStore.Images.Media.DATA} = ?",
                            arrayOf(path),
                            null
                        )?.use { cursor ->
                            if (cursor.moveToFirst()) {
                                val id = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID))
                                val contentUri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)

                                val deletedRows = context.contentResolver.delete(contentUri, null, null)
                                success = deletedRows > 0

                                if (success) {
                                    Log.d(TAG, "Successfully deleted via MediaStore content URI: $contentUri")
                                    updateSpaceFreed(fileSize)
                                    return@withContext fileSize
                                }
                            }
                        }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error with MediaStore query for file path: ${e.message}")
                }
            }

            if (!success) {
                Log.e(TAG, "All deletion methods failed for: $imageUri")

                return@withContext fileSize
            }

            updateSpaceFreed(fileSize)
            return@withContext fileSize
        } catch (e: Exception) {
            Log.e(TAG, "Exception in deletion process: ${e.message}")
            e.printStackTrace()
            return@withContext 0L
        }
    }

    private fun getPathFromUri(uri: Uri): String? {
        return when {
            uri.scheme.equals("file", ignoreCase = true) -> {
                uri.path
            }

            uri.scheme.equals("content", ignoreCase = true) -> {
                try {
                    var cursor: Cursor? = null
                    try {
                        val projection = arrayOf(MediaStore.Images.Media.DATA)
                        cursor = context.contentResolver.query(uri, projection, null, null, null)
                        if (cursor != null && cursor.moveToFirst()) {
                            val columnIndex = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATA)
                            return cursor.getString(columnIndex)
                        }
                    } finally {
                        cursor?.close()
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error getting path from URI: ${e.message}")
                }
                null
            }
            else -> null
        }
    }

    fun getFolderImageCount(folderName: String): Int {
        return _folderImages.value[folderName]?.size ?: 0
    }

    fun getHomeImageCount(): Int {
        return _homeImages.value.size
    }

    private suspend fun queryImages(): List<Uri> = withContext(Dispatchers.IO) {
        val images = mutableListOf<Uri>()

        try {
            val projection = arrayOf(
                MediaStore.Images.Media._ID,
                MediaStore.Images.Media.DATE_ADDED
            )

            val sortOrder = "${MediaStore.Images.Media.DATE_ADDED} DESC"

            context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                null,
                null,
                sortOrder
            )?.use { cursor ->
                val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idColumn)
                    val contentUri = ContentUris.withAppendedId(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        id
                    )
                    images.add(contentUri)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error querying images: ${e.message}")
        }

        return@withContext images
    }

    private suspend fun updateSpaceFreed(bytes: Long) = withContext(Dispatchers.IO) {
        try {
            val mainActivity = com.example.pic_grade.MainActivity.getInstance()
            mainActivity?.let { activity ->

                withContext(Dispatchers.Main) {
                    val appSettings = activity.getAppSettings()

                    val currentSpaceFreed = context.applicationContext.getSpaceFreedFlow().first()

                    context.applicationContext.updateSpaceFreed(currentSpaceFreed + bytes)

                    appSettings.spaceFreed = currentSpaceFreed + bytes
                }
            } ?: run {
                val appContext = context.applicationContext
                val currentSpaceFreed = appContext.getSpaceFreedFlow().first()
                appContext.updateSpaceFreed(currentSpaceFreed + bytes)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error updating space freed: ${e.message}")
        }
    }

    suspend fun refreshImages() = withContext(Dispatchers.IO) {
        try {
            loadFolderImages()
            Log.d(TAG, "Images refreshed, count: ${homeImages.value.size}")
        } catch (e: Exception) {
            Log.e(TAG, "Error refreshing images: ${e.message}")
        }
    }
}
