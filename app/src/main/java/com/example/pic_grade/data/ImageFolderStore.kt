package com.example.pic_grade.data

import android.content.Context

class ImageFolderStore(context: Context) {
    private val folders = context.getSharedPreferences("image_folders", Context.MODE_PRIVATE)
    private val classified = context.getSharedPreferences("classified_images", Context.MODE_PRIVATE)

    fun pendingImages(imageIds: List<Long>): List<Long> {
        val done = classified.all.keys
        return imageIds.filterNot { it.toString() in done }
    }

    fun saveClassification(categoryByImage: Map<Long, String>) = synchronized(lock) {
        if (categoryByImage.isEmpty()) return@synchronized

        val changed = mutableMapOf<String, MutableSet<String>>()
        fun folder(name: String) = changed.getOrPut(name) {
            folders.getStringSet(name, emptySet()).orEmpty().toMutableSet()
        }

        val editor = folders.edit()
        val classifiedEditor = classified.edit()
        for ((imageId, category) in categoryByImage) {
            val id = imageId.toString()
            folders.getString(id, null)?.let { folder(it).remove(id) }
            folder(category).add(id)
            editor.putString(id, category)
            classifiedEditor.putBoolean(id, true)
        }
        changed.forEach { (name, ids) -> editor.putStringSet(name, ids) }

        if (editor.commit()) classifiedEditor.commit()
    }

    companion object {
        val lock = Any()
    }
}
