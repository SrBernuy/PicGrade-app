package com.example.pic_grade.ui.upscaler

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class ImageOrientation {
    VERTICAL,
    HORIZONTAL
}

enum class UpscalerMode {
    PROPIO,
    PROFESIONAL
}

data class UpscalerState(
    val selectedImageUri: Uri? = null,
    val upscaledImageUri: Uri? = null,
    val sliderPosition: Float = 0.5f,
    val isProcessing: Boolean = false,
    val upscalerMode: UpscalerMode = UpscalerMode.PROFESIONAL,
    val imageOrientation: ImageOrientation = ImageOrientation.VERTICAL,
    val aspectRatio: Float = 1.0f,
    val modelLoadingError: String? = null
)

class UpscalerViewModel : ViewModel() {
    private val TAG = "UpscalerViewModel"

    private val _state = MutableStateFlow(UpscalerState())
    val state: StateFlow<UpscalerState> = _state.asStateFlow()

    private var modelPropio: ESRGANModel? = null
    private var modelProfesional: ESRGANModel? = null

    fun initModels(context: Context) {
        if (modelPropio != null && modelProfesional != null) return

        viewModelScope.launch(Dispatchers.IO) {
            try {
                if (modelProfesional == null) {
                    modelProfesional = try {
                        ESRGANModel(context, ESRGANModel.MODEL_PRO)
                    } catch (e: Exception) {
                        Log.e(TAG, "Error initializing professional model: ${e.message}", e)
                        updateError("Error al cargar modelo profesional. ${e.message?.take(50)}")
                        null
                    }
                }

                if (modelPropio == null) {
                    modelPropio = try {
                        ESRGANModel(context, ESRGANModel.MODEL_LITE)
                    } catch (e: Exception) {
                        Log.e(TAG, "Error initializing own model: ${e.message}", e)
                        updateError("Error al cargar modelo propio. ${e.message?.take(50)}")
                        null
                    }
                }

                Log.d(TAG, "Estado modelos: Propio=${modelPropio != null}, Pro=${modelProfesional != null}")

                if (modelProfesional == null && modelPropio != null &&
                    _state.value.upscalerMode == UpscalerMode.PROFESIONAL) {
                    withContext(Dispatchers.Main) {
                        _state.update { it.copy(upscalerMode = UpscalerMode.PROPIO) }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error general inicializando modelos: ${e.message}", e)
                updateError("Error iniciando modelos: ${e.message?.take(80)}")
            }
        }
    }

    fun setSelectedImage(uri: Uri?) {
        _state.update {
            it.copy(
                selectedImageUri = uri,
                upscaledImageUri = null,
                modelLoadingError = null
            )
        }
    }

    fun detectImageOrientation(context: Context) {
        val currentUri = _state.value.selectedImageUri ?: return

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val options = BitmapFactory.Options().apply {
                    inJustDecodeBounds = true
                }

                context.contentResolver.openInputStream(currentUri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, options)
                }

                if (options.outWidth <= 0 || options.outHeight <= 0) {
                    throw IOException("Dimensiones inválidas: ${options.outWidth}x${options.outHeight}")
                }

                val width = options.outWidth.toFloat()
                val height = options.outHeight.toFloat()
                val aspectRatio = width / height
                val orientation = if (width <= height) ImageOrientation.VERTICAL else ImageOrientation.HORIZONTAL

                _state.update {
                    it.copy(
                        imageOrientation = orientation,
                        aspectRatio = aspectRatio
                    )
                }

                Log.d(TAG, "Image: orientation=$orientation, aspect=$aspectRatio")
            } catch (e: Exception) {
                Log.e(TAG, "Error detecting orientation: ${e.message}")
            }
        }
    }

    fun setUpscalerMode(mode: UpscalerMode) {
        val modelDisponible = when (mode) {
            UpscalerMode.PROPIO -> modelPropio != null
            UpscalerMode.PROFESIONAL -> modelProfesional != null
        }

        if (modelDisponible) {
            _state.update { it.copy(upscalerMode = mode) }
            Log.d(TAG, "Modo upscaler cambiado a: $mode")
        } else {
            updateError("El modelo ${mode.name.lowercase()} no está disponible")
        }
    }

    fun updateSliderPosition(position: Float) {
        _state.update { it.copy(sliderPosition = position) }
    }

    fun upscaleImage(context: Context) {
        val currentUri = _state.value.selectedImageUri ?: return

        val modeloSeleccionado = when (_state.value.upscalerMode) {
            UpscalerMode.PROPIO -> modelPropio
            UpscalerMode.PROFESIONAL -> modelProfesional
        }

        if (modeloSeleccionado == null) {
            updateError("El modelo seleccionado no está disponible")
            return
        }

        _state.update { it.copy(isProcessing = true, modelLoadingError = null) }

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val bitmap = loadBitmapEfficiently(context, currentUri)
                    ?: throw IOException("No se pudo cargar la imagen")

                val startTime = System.currentTimeMillis()
                val outputBitmap = modeloSeleccionado.upscale(bitmap)
                val endTime = System.currentTimeMillis()

                bitmap.recycle()

                Log.d(TAG, "Processing time: ${endTime - startTime}ms with ${_state.value.upscalerMode}")

                val upscaledUri = saveBitmapTemporarily(context, outputBitmap)

                _state.update {
                    it.copy(
                        upscaledImageUri = upscaledUri,
                        isProcessing = false
                    )
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error during upscaling: ${e.message}", e)
                updateError("Error al procesar: ${e.message?.take(80)}")
                _state.update { it.copy(isProcessing = false) }
            }
        }
    }

    fun saveUpscaledImage(context: Context) {
        val upscaledUri = _state.value.upscaledImageUri ?: return

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val bitmap = loadBitmapEfficiently(context, upscaledUri)
                    ?: throw IOException("Error al cargar imagen para guardar")

                saveImageToGallery(context, bitmap, "PicGrade_Upscaled")

                bitmap.recycle()
            } catch (e: Exception) {
                Log.e(TAG, "Error saving image: ${e.message}", e)
                updateError("Error al guardar imagen: ${e.message?.take(80)}")
            }
        }
    }

    fun discardUpscaledImage() {
        _state.update { it.copy(upscaledImageUri = null) }
    }

    fun clearState() {
        _state.value = UpscalerState()
    }

    private fun updateError(message: String?) {
        viewModelScope.launch(Dispatchers.Main) {
            _state.update { it.copy(modelLoadingError = message) }
        }
    }

    private fun loadBitmapEfficiently(context: Context, uri: Uri): Bitmap? {
        return try {
            val options = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }

            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, options)
            }

            var sampleSize = 1
            val maxDimension = 1024

            if (options.outHeight > maxDimension || options.outWidth > maxDimension) {
                val heightRatio = Math.ceil(options.outHeight / maxDimension.toDouble()).toInt()
                val widthRatio = Math.ceil(options.outWidth / maxDimension.toDouble()).toInt()
                sampleSize = Math.max(heightRatio, widthRatio)
            }

            options.apply {
                inJustDecodeBounds = false
                inSampleSize = sampleSize
                inMutable = true
            }

            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, options)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error cargando bitmap: ${e.message}", e)
            null
        }
    }

    private fun saveBitmapTemporarily(context: Context, bitmap: Bitmap): Uri {
        val fileName = "temp_upscaled_${System.currentTimeMillis()}.jpg"
        val file = File(context.cacheDir, fileName)

        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)
        }

        return Uri.fromFile(file)
    }

    private fun saveImageToGallery(context: Context, bitmap: Bitmap, title: String): Uri? {
        val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
        val fileName = "${title}_${timeStamp}.jpg"

        val contentValues = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/PicGrade")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }

        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, contentValues)

        uri?.let {
            resolver.openOutputStream(it)?.use { outputStream ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 95, outputStream)
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                contentValues.clear()
                contentValues.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(it, contentValues, null, null)
            }
        }

        return uri
    }

    override fun onCleared() {
        super.onCleared()

        modelPropio?.close()
        modelProfesional?.close()

        modelPropio = null
        modelProfesional = null
    }
}
