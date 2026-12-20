package com.example.pic_grade.ui.home

import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.MediaStore
import android.text.format.Formatter
import android.util.Log
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImagePainter
import coil.compose.SubcomposeAsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.example.pic_grade.R
import com.example.pic_grade.data.ImageRepository
import com.example.pic_grade.navigation.Screen
import com.example.pic_grade.ui.animation.bounceClickable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.absoluteValue
import kotlin.math.roundToInt
import kotlin.math.min

data class ImageData(
    val uri: Uri,
    val aspectRatio: Float = 1.0f,
    val isHorizontal: Boolean = false,
    val size: Long = 0L,
    val date: Long = 0L
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onSwipeLeft: () -> Unit,
    onSwipeRight: () -> Unit,
    onSwipeUp: (Uri) -> Unit,
    onNavigateToFolders: () -> Unit = {}
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val configuration = LocalConfiguration.current
    val screenWidth = configuration.screenWidthDp.dp
    val screenHeight = configuration.screenHeightDp.dp
    val haptic = LocalHapticFeedback.current

    val imageRepository = remember { ImageRepository.getInstance(context) }
    val homeImagesFlow by imageRepository.homeImages.collectAsState()

    val imageDataList = remember(homeImagesFlow) {
        mutableStateListOf<ImageData>().apply {
            clear()

            homeImagesFlow.forEach { uri ->
                try {
                    val inputStream = context.contentResolver.openInputStream(uri)
                    val options = BitmapFactory.Options().apply {
                        inJustDecodeBounds = true
                    }
                    BitmapFactory.decodeStream(inputStream, null, options)
                    inputStream?.close()

                    val width = options.outWidth.toFloat()
                    val height = options.outHeight.toFloat()
                    val aspectRatio = width / height
                    val isHorizontal = width > height

                    var fileSize = 0L
                    var fileDate = 0L

                    context.contentResolver.query(
                        uri,
                        arrayOf(MediaStore.Images.Media.SIZE, MediaStore.Images.Media.DATE_ADDED),
                        null,
                        null,
                        null
                    )?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val sizeIndex = cursor.getColumnIndex(MediaStore.Images.Media.SIZE)
                            val dateIndex = cursor.getColumnIndex(MediaStore.Images.Media.DATE_ADDED)

                            if (sizeIndex != -1) fileSize = cursor.getLong(sizeIndex)
                            if (dateIndex != -1) fileDate = cursor.getLong(dateIndex) * 1000
                        }
                    }

                    add(ImageData(uri, aspectRatio, isHorizontal, fileSize, fileDate))
                } catch (e: Exception) {
                    add(ImageData(uri))
                }
            }
        }
    }

    var currentIndex by remember { mutableIntStateOf(0) }
    val currentImageData by remember(currentIndex, imageDataList) {
        derivedStateOf {
            if (imageDataList.isNotEmpty() && currentIndex < imageDataList.size) {
                imageDataList[currentIndex]
            } else {
                null
            }
        }
    }

    var offsetX by remember { mutableStateOf(0f) }
    var offsetY by remember { mutableStateOf(0f) }
    var swipeAction by remember { mutableStateOf<SwipeAction?>(null) }
    var isLoading by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        imageRepository.loadFolderImages()
    }

    val scale by animateFloatAsState(
        targetValue = if (swipeAction != null) 0.85f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "scale"
    )

    val rotationAngle by animateFloatAsState(
        targetValue = if (offsetX.absoluteValue > 100) offsetX * 0.08f else offsetX * 0.04f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "rotation"
    )

    val cardAlpha by animateFloatAsState(
        targetValue = if (offsetX.absoluteValue > 200 || offsetY < -200) 0.8f else 1f,
        animationSpec = tween(150),
        label = "cardAlpha"
    )

    val cardElevation by animateFloatAsState(
        targetValue = if (offsetX.absoluteValue > 50 || offsetY.absoluteValue > 50) 12f else 8f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "cardElevation"
    )

    val currentSwipeAction = when {
        offsetX < -20 -> SwipeAction.LEFT
        offsetX > 20 -> SwipeAction.RIGHT
        offsetY < -20 -> SwipeAction.UP
        else -> null
    }

    val leftIndicatorOpacity = (min(1f, offsetX.absoluteValue / 150f) * 0.9f + 0.1f).coerceIn(0.1f, 1f)
    val rightIndicatorOpacity = (min(1f, offsetX.absoluteValue / 150f) * 0.9f + 0.1f).coerceIn(0.1f, 1f)
    val upIndicatorOpacity = (min(1f, offsetY.absoluteValue / 150f) * 0.9f + 0.1f).coerceIn(0.1f, 1f)

    val leftIndicatorScale = (min(1.3f, (offsetX.absoluteValue / 200f) * 0.3f + 1f)).coerceIn(1f, 1.3f)
    val rightIndicatorScale = (min(1.3f, (offsetX.absoluteValue / 200f) * 0.3f + 1f)).coerceIn(1f, 1.3f)
    val upIndicatorScale = (min(1.3f, (offsetY.absoluteValue / 200f) * 0.3f + 1f)).coerceIn(1f, 1.3f)

    LaunchedEffect(currentIndex) {
        isLoading = true
        delay(120)
        isLoading = false
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        if (imageDataList.isEmpty() || currentIndex >= imageDataList.size) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Surface(
                    modifier = Modifier
                        .size(140.dp)
                        .shadow(
                            elevation = 8.dp,
                            shape = CircleShape,
                            ambientColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                            spotColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
                        ),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 4.dp
                ) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Image,
                            contentDescription = null,
                            modifier = Modifier
                                .size(70.dp)
                                .graphicsLayer {
                                    val scaleAnim = (System.currentTimeMillis() % 3000) / 3000f
                                    val scale = 0.9f + 0.1f * kotlin.math.sin(scaleAnim * 2 * kotlin.math.PI.toFloat())
                                    this.scaleX = scale
                                    this.scaleY = scale
                                },
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(32.dp))

                Text(
                    text = stringResource(R.string.no_images_to_review),
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 26.sp
                    ),
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onBackground
                )

                Spacer(modifier = Modifier.height(16.dp))

                Card(
                    modifier = Modifier
                        .fillMaxWidth(0.9f)
                        .padding(8.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                    ),
                    shape = RoundedCornerShape(16.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                ) {
                    Text(
                        text = stringResource(R.string.classify_and_send_description),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(20.dp),
                        lineHeight = 24.sp
                    )
                }

                Spacer(modifier = Modifier.height(40.dp))

                FilledTonalButton(
                    onClick = { onNavigateToFolders() },
                    modifier = Modifier
                        .fillMaxWidth(0.7f)
                        .height(56.dp)
                        .shadow(
                            elevation = 4.dp,
                            shape = RoundedCornerShape(28.dp),
                            ambientColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
                        ),
                    shape = RoundedCornerShape(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Category,
                        contentDescription = null,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        stringResource(R.string.go_to_folders),
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp
                    )
                }
            }
        } else {
            AnimatedVisibility(
                visible = currentSwipeAction == SwipeAction.LEFT,
                enter = fadeIn(animationSpec = tween(150)) + scaleIn(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                ),
                exit = fadeOut(animationSpec = tween(150))
            ) {
                Column(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(80.dp)
                            .scale(leftIndicatorScale)
                            .alpha(leftIndicatorOpacity)
                            .shadow(
                                elevation = 6.dp,
                                shape = CircleShape,
                                ambientColor = Color(0xFFFF5252).copy(alpha = 0.4f),
                                spotColor = Color(0xFFFF5252).copy(alpha = 0.4f)
                            )
                            .background(
                                color = Color(0xFFFF5252).copy(alpha = (offsetX.absoluteValue / 300).coerceIn(0.5f, 0.9f)),
                                shape = CircleShape
                            )
                            .border(
                                width = 2.dp,
                                color = Color.White.copy(alpha = 0.4f),
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = stringResource(R.string.cd_delete),
                            modifier = Modifier
                                .size(44.dp)
                                .scale(1f + (offsetX.absoluteValue / 500)),
                            tint = Color.White
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Card(
                        modifier = Modifier
                            .alpha(leftIndicatorOpacity)
                            .shadow(4.dp, RoundedCornerShape(16.dp)),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = Color(0xFFFF5252).copy(alpha = 0.95f)
                        ),
                        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.delete),
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = currentSwipeAction == SwipeAction.RIGHT,
                enter = fadeIn(animationSpec = tween(150)) + scaleIn(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                ),
                exit = fadeOut(animationSpec = tween(150))
            ) {
                Column(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(80.dp)
                            .scale(rightIndicatorScale)
                            .alpha(rightIndicatorOpacity)
                            .shadow(
                                elevation = 6.dp,
                                shape = CircleShape,
                                ambientColor = Color(0xFF4CAF50).copy(alpha = 0.4f),
                                spotColor = Color(0xFF4CAF50).copy(alpha = 0.4f)
                            )
                            .background(
                                color = Color(0xFF4CAF50).copy(alpha = (offsetX.absoluteValue / 300).coerceIn(0.5f, 0.9f)),
                                shape = CircleShape
                            )
                            .border(
                                width = 2.dp,
                                color = Color.White.copy(alpha = 0.4f),
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Done,
                            contentDescription = stringResource(R.string.cd_keep),
                            modifier = Modifier
                                .size(44.dp)
                                .scale(1f + (offsetX.absoluteValue / 500)),
                            tint = Color.White
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Card(
                        modifier = Modifier
                            .alpha(rightIndicatorOpacity)
                            .shadow(4.dp, RoundedCornerShape(16.dp)),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = Color(0xFF4CAF50).copy(alpha = 0.95f)
                        ),
                        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.save),
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = currentSwipeAction == SwipeAction.UP,
                enter = fadeIn(animationSpec = tween(150)) + scaleIn(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                ),
                exit = fadeOut(animationSpec = tween(150))
            ) {
                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(80.dp)
                            .scale(upIndicatorScale)
                            .alpha(upIndicatorOpacity)
                            .shadow(
                                elevation = 6.dp,
                                shape = CircleShape,
                                ambientColor = Color(0xFF2196F3).copy(alpha = 0.4f),
                                spotColor = Color(0xFF2196F3).copy(alpha = 0.4f)
                            )
                            .background(
                                color = Color(0xFF2196F3).copy(
                                    alpha = (offsetY.absoluteValue / 300).coerceIn(0.5f, 0.9f)
                                ),
                                shape = CircleShape
                            )
                            .border(
                                width = 2.dp,
                                color = Color.White.copy(alpha = 0.4f),
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoFixHigh,
                            contentDescription = stringResource(R.string.cd_upscale),
                            modifier = Modifier
                                .size(44.dp)
                                .scale(1f + (offsetY.absoluteValue / 500)),
                            tint = Color.White
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Card(
                        modifier = Modifier
                            .alpha(upIndicatorOpacity)
                            .shadow(4.dp, RoundedCornerShape(16.dp)),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = Color(0xFF2196F3).copy(alpha = 0.95f)
                        ),
                        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.upscale),
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            if (!isLoading && swipeAction == null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 8.dp)
                        .alpha(0.4f),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = stringResource(R.string.cd_swipe_delete),
                        modifier = Modifier
                            .size(32.dp)
                            .alpha(0.6f),
                        tint = Color(0xFFFF5252).copy(alpha = 0.7f)
                    )
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 8.dp)
                        .alpha(0.4f),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Done,
                        contentDescription = stringResource(R.string.cd_swipe_keep),
                        modifier = Modifier
                            .size(32.dp)
                            .alpha(0.6f),
                        tint = Color(0xFF4CAF50).copy(alpha = 0.7f)
                    )
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 8.dp)
                        .alpha(0.4f),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoFixHigh,
                        contentDescription = stringResource(R.string.cd_swipe_upscale),
                        modifier = Modifier
                            .size(32.dp)
                            .alpha(0.6f),
                        tint = Color(0xFF2196F3).copy(alpha = 0.7f)
                    )
                }
            }

            AnimatedVisibility(
                visible = !isLoading && swipeAction == null,
                enter = fadeIn(animationSpec = tween(300)) +
                        scaleIn(
                            initialScale = 0.9f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioLowBouncy,
                                stiffness = Spring.StiffnessLow
                            )
                        ),
                exit = when (swipeAction) {
                    SwipeAction.LEFT -> slideOutHorizontally(
                        targetOffsetX = { -it * 2 },
                        animationSpec = tween(300, easing = androidx.compose.animation.core.FastOutLinearInEasing)
                    ) + fadeOut(animationSpec = tween(200))
                    SwipeAction.RIGHT -> slideOutHorizontally(
                        targetOffsetX = { it * 2 },
                        animationSpec = tween(300, easing = androidx.compose.animation.core.FastOutLinearInEasing)
                    ) + fadeOut(animationSpec = tween(200))
                    SwipeAction.UP -> slideOutVertically(
                        targetOffsetY = { -it * 2 },
                        animationSpec = tween(300, easing = androidx.compose.animation.core.FastOutLinearInEasing)
                    ) + fadeOut(animationSpec = tween(200))
                    else -> fadeOut(animationSpec = tween(200))
                }
            ) {
                Surface(
                    modifier = Modifier
                        .padding(16.dp)
                        .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            rotationZ = rotationAngle
                            alpha = cardAlpha
                        }
                        .wrapContentSize()
                        .shadow(
                            elevation = cardElevation.dp,
                            shape = RoundedCornerShape(20.dp),
                            ambientColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                            spotColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
                        )
                        .clip(RoundedCornerShape(20.dp))
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                },
                                onDragEnd = {
                                    when {
                                        offsetX < -100 -> {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            swipeAction = SwipeAction.LEFT
                                            coroutineScope.launch {
                                                val imageToDelete = currentImageData?.uri

                                                delay(150)
                                                onSwipeLeft()

                                                imageToDelete?.let { uri ->
                                                    try {
                                                        imageRepository.queueImageForDeletion(uri)

                                                        if (currentIndex < imageDataList.size) {
                                                            imageDataList.removeAt(currentIndex)
                                                        }

                                                        if (currentIndex >= imageDataList.size && imageDataList.isNotEmpty()) {
                                                            currentIndex = maxOf(0, imageDataList.size - 1)
                                                        }
                                                    } catch (e: Exception) {
                                                        Log.e("HomeScreen", "Error queuing image for deletion: ${e.message}")
                                                    }
                                                }

                                                offsetX = 0f
                                                offsetY = 0f
                                                swipeAction = null
                                            }
                                        }
                                        offsetX > 100 -> {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            swipeAction = SwipeAction.RIGHT
                                            coroutineScope.launch {
                                                delay(150)
                                                onSwipeRight()

                                                currentImageData?.uri?.let { imageRepository.removeImageFromHome(it) }
                                                imageDataList.removeAt(currentIndex)
                                                if (currentIndex >= imageDataList.size) {
                                                    currentIndex = maxOf(0, imageDataList.size - 1)
                                                }
                                                offsetX = 0f
                                                offsetY = 0f
                                                swipeAction = null
                                            }
                                        }
                                        offsetY < -100 -> {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            swipeAction = SwipeAction.UP
                                            coroutineScope.launch {
                                                delay(150)
                                                currentImageData?.let { imageData ->
                                                    onSwipeUp(imageData.uri)
                                                }
                                                offsetX = 0f
                                                offsetY = 0f
                                                swipeAction = null
                                            }
                                        }
                                        else -> {
                                            coroutineScope.launch {
                                                val animatableX = Animatable(offsetX)
                                                val animatableY = Animatable(offsetY)

                                                launch {
                                                    animatableX.animateTo(
                                                        targetValue = 0f,
                                                        animationSpec = spring(
                                                            dampingRatio = Spring.DampingRatioMediumBouncy,
                                                            stiffness = Spring.StiffnessMedium
                                                        )
                                                    ) {
                                                        offsetX = this.value
                                                    }
                                                }

                                                launch {
                                                    animatableY.animateTo(
                                                        targetValue = 0f,
                                                        animationSpec = spring(
                                                            dampingRatio = Spring.DampingRatioMediumBouncy,
                                                            stiffness = Spring.StiffnessMedium
                                                        )
                                                    ) {
                                                        offsetY = this.value
                                                    }
                                                }
                                            }
                                        }
                                    }
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()

                                    offsetX += dragAmount.x * 1.1f
                                    offsetY += dragAmount.y * 1.1f

                                    if (offsetX.absoluteValue == 100f || offsetY.absoluteValue == 100f) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                }
                            )
                        },
                    color = MaterialTheme.colorScheme.surface
                ) {
                    val calculatedWidth = if (currentImageData?.isHorizontal == true) {
                        (screenWidth * 0.9f).coerceAtMost(480.dp)
                    } else {
                        (screenHeight * 0.6f * (currentImageData?.aspectRatio ?: 1f)).coerceAtMost(360.dp)
                    }

                    val calculatedHeight = if (currentImageData?.isHorizontal == true) {
                        (calculatedWidth.value / (currentImageData?.aspectRatio ?: 1f)).dp
                    } else {
                        (screenHeight * 0.6f).coerceAtMost(580.dp)
                    }

                    Box {
                        Column {
                            Box(
                                modifier = Modifier
                                    .width(calculatedWidth)
                                    .height(calculatedHeight)
                            ) {
                                SubcomposeAsyncImage(
                                    model = ImageRequest.Builder(context)
                                        .data(currentImageData?.uri)
                                        .crossfade(true)
                                        .memoryCachePolicy(CachePolicy.ENABLED)
                                        .diskCachePolicy(CachePolicy.ENABLED)
                                        .build(),
                                    contentDescription = stringResource(R.string.cd_current_image),
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Fit,
                                    loading = {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(
                                                    brush = Brush.verticalGradient(
                                                        colors = listOf(
                                                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f),
                                                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.9f)
                                                        )
                                                    )
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(48.dp),
                                                color = MaterialTheme.colorScheme.primary,
                                                strokeWidth = 3.dp
                                            )
                                        }
                                    }
                                )

                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            brush = Brush.verticalGradient(
                                                colors = listOf(
                                                    Color.Transparent,
                                                    Color.Black.copy(alpha = 0.05f),
                                                    Color.Black.copy(alpha = 0.2f),
                                                    Color.Black.copy(alpha = 0.4f)
                                                ),
                                                startY = 0f,
                                                endY = Float.POSITIVE_INFINITY
                                            )
                                        )
                                )

                                if (currentImageData?.size != 0L) {
                                    Card(
                                        modifier = Modifier
                                            .align(Alignment.BottomStart)
                                            .padding(12.dp)
                                            .alpha(0.95f)
                                            .shadow(4.dp, RoundedCornerShape(12.dp)),
                                        shape = RoundedCornerShape(12.dp),
                                        colors = CardDefaults.cardColors(
                                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
                                        ),
                                        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Info,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            val formattedSize = remember(currentImageData?.size) {
                                                Formatter.formatFileSize(context, currentImageData?.size ?: 0)
                                            }
                                            val formattedDate = remember(currentImageData?.date) {
                                                if (currentImageData?.date != 0L) {
                                                    SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
                                                        .format(Date(currentImageData?.date ?: 0))
                                                } else {
                                                    context.getString(R.string.unknown_date)
                                                }
                                            }
                                            Text(
                                                text = "$formattedSize • $formattedDate",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Medium,
                                                overflow = TextOverflow.Ellipsis,
                                                maxLines = 1,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (imageDataList.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 20.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (imageDataList.size <= 6) {
                        repeat(imageDataList.size) { index ->
                            val isActive = index == currentIndex
                            val dotSize = if (isActive) 10.dp else 6.dp
                            val dotColor = if (isActive)
                                MaterialTheme.colorScheme.primary
                            else
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)

                            Box(
                                modifier = Modifier
                                    .padding(horizontal = 4.dp)
                                    .size(dotSize)
                                    .shadow(
                                        elevation = if (isActive) 2.dp else 0.dp,
                                        shape = CircleShape,
                                        ambientColor = if (isActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f) else Color.Transparent
                                    )
                                    .background(
                                        color = dotColor,
                                        shape = CircleShape
                                    )
                                    .then(
                                        if (isActive) {
                                            Modifier.border(
                                                width = 1.dp,
                                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.3f),
                                                shape = CircleShape
                                            )
                                        } else Modifier
                                    )
                            )
                        }
                    } else {
                        Card(
                            modifier = Modifier
                                .shadow(4.dp, RoundedCornerShape(16.dp)),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.9f)
                            ),
                            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = "${currentIndex + 1}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = " / ${imageDataList.size}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            }

            if (isLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.6f))
                        .blur(4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        modifier = Modifier
                            .size(100.dp)
                            .shadow(8.dp, CircleShape),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)
                    ) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(60.dp),
                                color = MaterialTheme.colorScheme.primary,
                                strokeWidth = 4.dp
                            )
                        }
                    }
                }
            }
        }
    }
}

enum class SwipeAction {
    LEFT, RIGHT, UP
}
