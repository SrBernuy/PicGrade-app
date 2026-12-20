package com.example.pic_grade.ui.daterange

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.pic_grade.R
import com.example.pic_grade.data.ImageFolderStore
import com.example.pic_grade.data.ImageRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class DateRangeViewModel(
    private val context: Context,
    private val imageRepository: ImageRepository
) : ViewModel() {
    data class DateRangeState(
        val startDate: LocalDate? = null,
        val endDate: LocalDate? = null,
        val images: List<Uri> = emptyList(),
        val isLoading: Boolean = false,
        val error: String? = null,
        val operationSuccessful: Boolean = false
    )

    private val _state = MutableStateFlow(DateRangeState())
    val state: StateFlow<DateRangeState> = _state.asStateFlow()

    private val imageCache = mutableMapOf<String, List<Uri>>()

    private var lastOperation: (() -> Unit)? = null

    fun setStartDate(date: LocalDate) {
        _state.update { it.copy(startDate = date) }
    }

    fun setEndDate(date: LocalDate) {
        _state.update { it.copy(endDate = date) }
    }

    fun loadImagesInRange() {
        lastOperation = { loadImagesInRange() }
        loadImagesInRange(_state.value.startDate, _state.value.endDate)
    }

    private fun loadImagesInRange(startDate: LocalDate?, endDate: LocalDate?) {
        if (startDate == null || endDate == null) {
            _state.update { it.copy(error = context.getString(R.string.select_both_dates)) }
            return
        }

        if (startDate.isAfter(endDate)) {
            _state.update { it.copy(error = context.getString(R.string.date_range_error)) }
            return
        }

        val cacheKey = "${startDate.format(DateTimeFormatter.ISO_DATE)}_${endDate.format(DateTimeFormatter.ISO_DATE)}"

        if (imageCache.containsKey(cacheKey)) {
            _state.update { it.copy(
                images = imageCache[cacheKey] ?: emptyList(),
                isLoading = false,
                error = null,
                operationSuccessful = false
            )}
            return
        }

        viewModelScope.launch {
            try {
                _state.update { it.copy(isLoading = true, error = null, operationSuccessful = false) }

                val images = getImagesInDateRange(startDate, endDate)

                imageCache[cacheKey] = images

                _state.update { it.copy(images = images, isLoading = false) }
                Log.d("DateRangeViewModel", "Loaded ${images.size} images in date range")

                if (images.isEmpty()) {
                    _state.update { it.copy(error = context.getString(R.string.no_images_in_date_range)) }
                }
            } catch (e: Exception) {
                Log.e("DateRangeViewModel", "Error loading images", e)
                val errorMessage = when {
                    e is SecurityException -> context.getString(R.string.permission_error)
                    e.message?.contains("storage") == true -> context.getString(R.string.storage_error)
                    else -> e.message ?: context.getString(R.string.unknown_error)
                }
                _state.update { it.copy(isLoading = false, error = errorMessage) }
            }
        }
    }

    private suspend fun getImagesInDateRange(startDate: LocalDate, endDate: LocalDate): List<Uri> = withContext(Dispatchers.IO) {
        val images = mutableListOf<Uri>()

        try {
            val startSeconds = startDate.atStartOfDay(ZoneId.systemDefault()).toEpochSecond()

            val endSeconds = endDate.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toEpochSecond()

            val projection = arrayOf(
                MediaStore.Images.Media._ID,
                MediaStore.Images.Media.DATE_ADDED
            )

            val selection = "${MediaStore.Images.Media.DATE_ADDED} >= ? AND ${MediaStore.Images.Media.DATE_ADDED} <= ?"
            val selectionArgs = arrayOf(startSeconds.toString(), endSeconds.toString())

            val sortOrder = "${MediaStore.Images.Media.DATE_ADDED} DESC"

            context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                selectionArgs,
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
            Log.e("DateRangeViewModel", "Error querying images: ${e.message}")
            throw e
        }

        return@withContext images
    }

    fun clearError() {
        _state.update { it.copy(error = null) }
    }

    suspend fun sendImagesToHome(): Boolean {
        lastOperation = { viewModelScope.launch { sendImagesToHome() } }

        return try {
            val folderName = "DateRange"
            val images = _state.value.images

            if (images.isEmpty()) {
                _state.update { it.copy(error = context.getString(R.string.no_images_to_send)) }
                return false
            }

            _state.update { it.copy(isLoading = true, error = null) }

            val imageIds = images.mapNotNull { uri ->
                try {
                    ContentUris.parseId(uri).toString()
                } catch (e: Exception) {
                    Log.e("DateRangeViewModel", "Error parsing URI: $uri", e)
                    null
                }
            }.toSet()

            if (imageIds.isEmpty()) {
                _state.update { it.copy(isLoading = false, error = context.getString(R.string.no_valid_images)) }
                return false
            }

            synchronized(ImageFolderStore.lock) {
                val sharedPrefs = context.getSharedPreferences("image_folders", Context.MODE_PRIVATE)
                val editor = sharedPrefs.edit()
                imageIds.groupBy { sharedPrefs.getString(it, null) }.forEach { (folder, ids) ->
                    if (folder != null) {
                        val current = sharedPrefs.getStringSet(folder, emptySet()).orEmpty()
                        editor.putStringSet(folder, current - ids.toSet())
                    }
                }
                editor.putStringSet(folderName, imageIds)
                imageIds.forEach { editor.putString(it, folderName) }
                editor.apply()
            }

            val classPrefs = context.getSharedPreferences("image_classification", Context.MODE_PRIVATE)
            val homeImages = classPrefs.getStringSet("home_images", emptySet())?.toMutableSet() ?: mutableSetOf()

            homeImages.addAll(images.map { it.toString() })
            classPrefs.edit().putStringSet("home_images", homeImages).apply()

            imageRepository.loadFolderImages()

            imageRepository.sendImagesToHome(folderName)

            delay(500)

            imageRepository.loadFolderImages()

            _state.update { it.copy(isLoading = false, operationSuccessful = true) }

            delay(1000)
            _state.update { it.copy(operationSuccessful = false) }

            true
        } catch (e: Exception) {
            Log.e("DateRangeViewModel", "Error sending images to home", e)
            val errorMessage = when {
                e is SecurityException -> context.getString(R.string.permission_error_send)
                e.message?.contains("storage") == true -> context.getString(R.string.storage_error_send)
                else -> e.message ?: context.getString(R.string.unknown_error_send)
            }
            _state.update { it.copy(isLoading = false, error = errorMessage) }
            false
        }
    }

    fun retryLastOperation() {
        lastOperation?.invoke()
    }

    class Factory(private val context: Context) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(DateRangeViewModel::class.java)) {
                return DateRangeViewModel(
                    context.applicationContext,
                    ImageRepository.getInstance(context.applicationContext)
                ) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class")
        }
    }
}
