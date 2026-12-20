package com.picgrade.feature_duplicates.presentation

import android.app.Application
import android.content.ContentResolver
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.picgrade.feature_duplicates.domain.DuplicateDetector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

data class DuplicatesState(
    val isLoading: Boolean = false,
    val duplicateGroups: Map<String, List<Uri>> = emptyMap(),
    val selectedGroup: String? = null,
    val selectedImages: Set<Uri> = emptySet()
)

class DuplicatesViewModel(application: Application) : AndroidViewModel(application) {
    companion object {
        private const val TAG = "DuplicatesViewModel"
        private const val PREFS_NAME = "duplicates_data"
        private const val DUPLICATES_KEY = "duplicate_groups"
    }

    private val context = application.applicationContext
    private val duplicateDetector = DuplicateDetector(context)
    private val scanInProgress = AtomicBoolean(false)

    private val _state = MutableStateFlow(DuplicatesState())
    val state: StateFlow<DuplicatesState> = _state.asStateFlow()

    fun scanForDuplicates() {
        if (scanInProgress.getAndSet(true)) {
            return
        }

        viewModelScope.launch {
            try {
                _state.update { it.copy(isLoading = true) }

                val imageUris = getDeviceImages()

                val duplicates = duplicateDetector.findDuplicates(imageUris)

                _state.update {
                    it.copy(
                        isLoading = false,
                        duplicateGroups = duplicates
                    )
                }

                saveDuplicateGroups(duplicates)

                Log.d(TAG, "Duplicate scan complete. Found ${duplicates.size} groups")
            } catch (e: Exception) {
                Log.e(TAG, "Error scanning for duplicates", e)
                _state.update { it.copy(isLoading = false) }
            } finally {
                scanInProgress.set(false)
            }
        }
    }

    fun loadSavedDuplicates() {
        viewModelScope.launch {
            try {
                _state.update { it.copy(isLoading = true) }

                val sharedPrefs = context.getSharedPreferences(PREFS_NAME, 0)
                val duplicateGroupsMap = mutableMapOf<String, List<Uri>>()

                val groupKeys = sharedPrefs.all.keys.filter { it.startsWith(DUPLICATES_KEY) }

                for (key in groupKeys) {
                    val groupName = key.substringAfter("${DUPLICATES_KEY}_")
                    val uriStrings = sharedPrefs.getStringSet(key, emptySet()) ?: emptySet()

                    if (uriStrings.isNotEmpty()) {
                        val uris = uriStrings.mapNotNull {
                            try {
                                Uri.parse(it)
                            } catch (e: Exception) {
                                null
                            }
                        }

                        if (uris.size > 1) {
                            duplicateGroupsMap[groupName] = uris
                        }
                    }
                }

                _state.update {
                    it.copy(
                        isLoading = false,
                        duplicateGroups = duplicateGroupsMap
                    )
                }

                Log.d(TAG, "Loaded ${duplicateGroupsMap.size} duplicate groups")
            } catch (e: Exception) {
                Log.e(TAG, "Error loading saved duplicates", e)
                _state.update { it.copy(isLoading = false) }
            }
        }
    }

    fun selectGroup(groupId: String?) {
        _state.update {
            it.copy(
                selectedGroup = groupId,
                selectedImages = emptySet()
            )
        }
    }

    fun toggleImageSelection(uri: Uri) {
        _state.update { state ->
            val updatedSelection = state.selectedImages.toMutableSet()

            if (uri in updatedSelection) {
                updatedSelection.remove(uri)
            } else {
                updatedSelection.add(uri)
            }

            state.copy(selectedImages = updatedSelection)
        }
    }

    fun deleteSelectedImages() {
        val selectedImages = _state.value.selectedImages
        if (selectedImages.isEmpty()) return

        val selectedGroupId = _state.value.selectedGroup ?: return
        val currentGroup = _state.value.duplicateGroups[selectedGroupId] ?: return

        viewModelScope.launch {
            try {
                for (uri in selectedImages) {
                    try {
                        context.contentResolver.delete(uri, null, null)
                    } catch (e: Exception) {
                        Log.e(TAG, "Error deleting image: $uri", e)
                    }
                }

                val updatedGroups = _state.value.duplicateGroups.toMutableMap()
                val remainingImages = currentGroup.filter { it !in selectedImages }

                if (remainingImages.size <= 1) {
                    updatedGroups.remove(selectedGroupId)

                    val sharedPrefs = context.getSharedPreferences(PREFS_NAME, 0)
                    sharedPrefs.edit().remove("${DUPLICATES_KEY}_$selectedGroupId").apply()
                } else {
                    updatedGroups[selectedGroupId] = remainingImages

                    saveDuplicateGroup(selectedGroupId, remainingImages)
                }

                _state.update {
                    it.copy(
                        duplicateGroups = updatedGroups,
                        selectedImages = emptySet(),
                        selectedGroup = if (updatedGroups.containsKey(selectedGroupId)) selectedGroupId else null
                    )
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error deleting selected images", e)
            }
        }
    }

    fun clearAllDuplicates() {
        viewModelScope.launch {
            try {
                val sharedPrefs = context.getSharedPreferences(PREFS_NAME, 0)
                sharedPrefs.edit().clear().apply()

                _state.update {
                    it.copy(
                        duplicateGroups = emptyMap(),
                        selectedGroup = null,
                        selectedImages = emptySet()
                    )
                }

                Log.d(TAG, "Cleared all duplicate groups")
            } catch (e: Exception) {
                Log.e(TAG, "Error clearing duplicates", e)
            }
        }
    }

    private suspend fun getDeviceImages(): List<Uri> = withContext(Dispatchers.IO) {
        val imageUris = mutableListOf<Uri>()

        try {
            val projection = arrayOf(MediaStore.Images.Media._ID)

            context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                null,
                null,
                null
            )?.use { cursor ->
                val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idColumn)
                    val contentUri = Uri.withAppendedPath(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        id.toString()
                    )

                    imageUris.add(contentUri)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error querying images", e)
        }

        return@withContext imageUris
    }

    private fun saveDuplicateGroups(groups: Map<String, List<Uri>>) {
        val sharedPrefs = context.getSharedPreferences(PREFS_NAME, 0)
        val editor = sharedPrefs.edit()

        editor.clear()

        for ((groupId, uris) in groups) {
            val uriStrings = uris.map { it.toString() }.toSet()
            editor.putStringSet("${DUPLICATES_KEY}_$groupId", uriStrings)
        }

        editor.apply()
    }

    private fun saveDuplicateGroup(groupId: String, uris: List<Uri>) {
        val sharedPrefs = context.getSharedPreferences(PREFS_NAME, 0)
        val uriStrings = uris.map { it.toString() }.toSet()
        sharedPrefs.edit().putStringSet("${DUPLICATES_KEY}_$groupId", uriStrings).apply()
    }
}
