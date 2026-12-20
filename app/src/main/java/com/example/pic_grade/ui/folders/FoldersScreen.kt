package com.example.pic_grade.ui.folders

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.QuestionMark
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.TextFormat
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Divider
import androidx.compose.material3.ElevatedButton
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.LifecycleOwner
import androidx.work.WorkInfo
import androidx.work.WorkManager
import coil.compose.AsyncImage
import com.example.pic_grade.R
import com.example.pic_grade.data.ImageRepository
import com.example.pic_grade.ui.animation.bounceClickable
import com.example.pic_grade.ui.theme.CardShape
import com.example.pic_grade.utils.ImageProcessingWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import android.content.Context
import android.util.Log

data class FolderItem(
    val id: String,
    val name: String,
    val icon: ImageVector,
    val imageCount: Int,
    val isSystemFolder: Boolean = false,
    val thumbnailUrl: String? = null,
    val isSpecialFolder: Boolean = false
)

data class ImageItem(
    val id: String,
    val url: String
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun FoldersScreen(
    onNavigateToDuplicates: () -> Unit = {},
    onNavigateToDateRange: () -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val imageRepository = remember { ImageRepository.getInstance(context) }
    val folderImagesMap by imageRepository.folderImages.collectAsState()

    var selectedFolder by remember { mutableStateOf<String?>(null) }

    var isClassifying by remember { mutableStateOf(false) }
    var classificationProgress by remember { mutableStateOf(0f) }
    var classifiedCount by remember { mutableStateOf(0) }
    var classificationTotal by remember { mutableStateOf(0) }

    val specialFolders = remember {
        listOf(
            FolderItem(
                id = "duplicates",
                name = "Similar Images",
                icon = Icons.Filled.ContentCopy,
                imageCount = 0,
                isSystemFolder = true,
                isSpecialFolder = true
            ),
            FolderItem(
                id = "daterange",
                name = "Filter by Date",
                icon = Icons.Filled.DateRange,
                imageCount = 0,
                isSystemFolder = true,
                isSpecialFolder = true
            )
        )
    }

    val folders = remember(folderImagesMap) {
        buildList {
            addAll(folderImagesMap.map { (folderName, images) ->
                FolderItem(
                    id = folderName,
                    name = folderName,
                    icon = getFolderIcon(folderName),
                    imageCount = images.size,
                    thumbnailUrl = images.firstOrNull()?.toString()
                )
            })
        }
    }

    val currentFolderImages = remember(selectedFolder, folderImagesMap) {
        selectedFolder?.let { folderName ->
            folderImagesMap[folderName] ?: emptyList()
        } ?: emptyList()
    }

    val contentScale by animateFloatAsState(
        targetValue = if (selectedFolder != null) 1f else 0.98f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "contentScale"
    )

    LaunchedEffect(Unit) {
        imageRepository.loadFolderImages()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = selectedFolder?.let { folderDisplayName(it) } ?: stringResource(R.string.folders),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                },
                navigationIcon = {
                    if (selectedFolder != null) {
                        IconButton(
                            onClick = { selectedFolder = null },
                            modifier = Modifier
                                .padding(start = 8.dp)
                                .shadow(2.dp, CircleShape)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surface)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.back),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                ),
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            )
        },
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState) { data ->
                Snackbar(
                    modifier = Modifier
                        .padding(16.dp)
                        .shadow(4.dp, RoundedCornerShape(8.dp)),
                    shape = RoundedCornerShape(8.dp),
                    snackbarData = data
                )
            }
        },
        floatingActionButton = {
            if (selectedFolder != null && currentFolderImages.isNotEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = {
                        selectedFolder?.let { folderName ->
                            coroutineScope.launch {
                                imageRepository.sendImagesToHome(folderName)
                                selectedFolder = null
                                snackbarHostState.showSnackbar(
                                    message = context.getString(R.string.images_sent_to_home)
                                )
                            }
                        }
                    },
                    icon = {
                        Icon(
                            imageVector = Icons.Filled.Home,
                            contentDescription = stringResource(R.string.cd_send_to_home)
                        )
                    },
                    text = {
                        Text(
                            text = stringResource(R.string.send_to_home),
                            fontWeight = FontWeight.Medium
                        )
                    },
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    expanded = true
                )
            } else if (!isClassifying && folders.isEmpty() && specialFolders.isEmpty()) {
                FloatingActionButton(
                    onClick = {
                        startClassification(
                            context = context,
                            lifecycleOwner = lifecycleOwner,
                            coroutineScope = coroutineScope,
                            snackbarHostState = snackbarHostState,
                            imageRepository = imageRepository,
                            onClassificationStart = { isClassifying = true; classificationProgress = 0f },
                            onProgressUpdate = { current, total ->
                                classificationProgress = if (total > 0) current.toFloat() / total else 0f
                                classifiedCount = current; classificationTotal = total
                            },
                            onClassificationComplete = {
                                coroutineScope.launch {
                                    imageRepository.loadFolderImages()
                                    snackbarHostState.showSnackbar(
                                        message = context.getString(R.string.classification_completed)
                                    )
                                    isClassifying = false
                                }
                            },
                            onClassificationError = {
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(
                                        message = context.getString(R.string.classification_error)
                                    )
                                    isClassifying = false
                                }
                            }
                        )
                    },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = CircleShape,
                    modifier = Modifier.shadow(6.dp, CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Filled.SmartToy,
                        contentDescription = stringResource(R.string.classify),
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        if (selectedFolder == null) {
            if (isClassifying) {
                AnimatedVisibility(
                    visible = true,
                    enter = fadeIn() + slideInVertically(initialOffsetY = { it / 2 }),
                    exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 2 })
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(padding),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(160.dp)
                                .padding(16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                progress = { 1f },
                                modifier = Modifier.size(140.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                strokeWidth = 12.dp
                            )

                            CircularProgressIndicator(
                                progress = { classificationProgress },
                                modifier = Modifier.size(140.dp),
                                color = MaterialTheme.colorScheme.primary,
                                strokeWidth = 12.dp
                            )

                            Text(
                                text = "${(classificationProgress * 100).toInt()}%",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                        }

                        Spacer(modifier = Modifier.height(24.dp))

                        Text(
                            text = stringResource(R.string.classifying_images),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )

                        Spacer(modifier = Modifier.height(32.dp))

                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.8f)
                                .height(12.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(classificationProgress)
                                    .fillMaxHeight()
                                    .background(
                                        brush = Brush.horizontalGradient(
                                            colors = listOf(
                                                MaterialTheme.colorScheme.primary,
                                                MaterialTheme.colorScheme.secondary
                                            )
                                        )
                                    )
                            )
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        if (classificationTotal > 0) {
                            Card(
                                shape = RoundedCornerShape(12.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                                ),
                                modifier = Modifier
                                    .padding(16.dp)
                                    .fillMaxWidth(0.8f)
                            ) {
                                Text(
                                    text = stringResource(
                                        R.string.classification_progress,
                                        classifiedCount,
                                        classificationTotal,
                                        (classificationProgress * 100).toInt()
                                    ),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(16.dp)
                                )
                            }
                        }
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .graphicsLayer {
                            scaleX = contentScale
                            scaleY = contentScale
                        }
                ) {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        if (specialFolders.isNotEmpty()) {
                            item {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 8.dp, top = 8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primaryContainer),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Category,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }

                                    Spacer(modifier = Modifier.width(12.dp))

                                    Text(
                                        text = stringResource(R.string.special_folders),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onBackground
                                    )
                                }
                            }

                            items(specialFolders, key = { it.id }) { folder ->
                                SpecialFolderCard(
                                    folder = folder,
                                    onClick = {
                                        when (folder.id) {
                                            "duplicates" -> onNavigateToDuplicates()
                                            "daterange" -> onNavigateToDateRange()
                                            else -> selectedFolder = folder.id
                                        }
                                    },
                                    modifier = Modifier.animateItemPlacement()
                                )
                            }

                            item {
                                Divider(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 16.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                    thickness = 1.dp
                                )
                            }
                        }

                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primaryContainer),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.SmartToy,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }

                                    Spacer(modifier = Modifier.width(12.dp))

                                    Text(
                                        text = stringResource(R.string.category_folders),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onBackground
                                    )
                                }

                                Button(
                                    onClick = {
                                        startClassification(
                                            context = context,
                                            lifecycleOwner = lifecycleOwner,
                                            coroutineScope = coroutineScope,
                                            snackbarHostState = snackbarHostState,
                                            imageRepository = imageRepository,
                                            onClassificationStart = { isClassifying = true; classificationProgress = 0f },
                                            onProgressUpdate = { current, total ->
                                                classificationProgress = if (total > 0) current.toFloat() / total else 0f
                                                classifiedCount = current; classificationTotal = total
                                            },
                                            onClassificationComplete = {
                                                coroutineScope.launch {
                                                    imageRepository.loadFolderImages()
                                                    snackbarHostState.showSnackbar(
                                                        message = context.getString(R.string.classification_completed)
                                                    )
                                                    isClassifying = false
                                                }
                                            },
                                            onClassificationError = {
                                                coroutineScope.launch {
                                                    snackbarHostState.showSnackbar(
                                                        message = context.getString(R.string.classification_error)
                                                    )
                                                    isClassifying = false
                                                }
                                            }
                                        )
                                    },
                                    enabled = !isClassifying,
                                    modifier = Modifier
                                        .height(40.dp),
                                    shape = RoundedCornerShape(20.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary
                                    )
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.SmartToy,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = stringResource(R.string.classify),
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 14.sp
                                    )
                                }
                            }
                        }

                        if (folders.isEmpty()) {
                            item {
                                ElevatedCard(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 16.dp),
                                    elevation = CardDefaults.cardElevation(
                                        defaultElevation = 4.dp
                                    ),
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.surface
                                    ),
                                    shape = RoundedCornerShape(16.dp)
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(16.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.SmartToy,
                                            contentDescription = null,
                                            modifier = Modifier
                                                .size(48.dp)
                                                .padding(bottom = 8.dp),
                                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
                                        )

                                        Text(
                                            text = stringResource(R.string.no_folders),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.padding(vertical = 8.dp)
                                        )

                                        Text(
                                            text = stringResource(R.string.press_classify_button),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.padding(horizontal = 16.dp)
                                        )
                                    }
                                }
                            }
                        }

                        if (folders.isNotEmpty()) {
                            items(folders, key = { it.id }) { folder ->
                                FolderCard(
                                    folder = folder,
                                    onClick = { selectedFolder = folder.id },
                                    modifier = Modifier.animateItemPlacement(
                                        animationSpec = spring(
                                            dampingRatio = Spring.DampingRatioMediumBouncy,
                                            stiffness = Spring.StiffnessLow
                                        )
                                    )
                                )
                            }
                        }
                    }
                }
            }
        } else {
            AnimatedVisibility(
                visible = true,
                enter = fadeIn() + expandVertically(
                    expandFrom = Alignment.Top,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessLow
                    )
                ),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                ) {
                    if (selectedFolder == "Unclassified" && currentFolderImages.isNotEmpty()) {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                            ),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.QuestionMark,
                                    contentDescription = null,
                                    modifier = Modifier
                                        .size(24.dp)
                                        .padding(end = 12.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = stringResource(R.string.unclassified_hint),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    if (currentFolderImages.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Card(
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                                ),
                                modifier = Modifier
                                    .padding(16.dp)
                                    .fillMaxWidth(0.8f)
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.padding(24.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.QuestionMark,
                                        contentDescription = null,
                                        modifier = Modifier
                                            .size(48.dp)
                                            .padding(bottom = 16.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )

                                    Text(
                                        text = stringResource(R.string.no_images_in_folder),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }
                    else {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 120.dp),
                            contentPadding = PaddingValues(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            items(currentFolderImages) { imageUri ->
                                Card(
                                    modifier = Modifier
                                        .padding(4.dp)
                                        .fillMaxWidth()
                                        .aspectRatio(1f)
                                        .shadow(
                                            elevation = 4.dp,
                                            shape = CardShape,
                                            ambientColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
                                        ),
                                    elevation = CardDefaults.cardElevation(
                                        defaultElevation = 0.dp
                                    ),
                                    shape = CardShape
                                ) {
                                    Box {
                                        AsyncImage(
                                            model = imageUri,
                                            contentDescription = null,
                                            modifier = Modifier.fillMaxSize(),
                                            contentScale = ContentScale.Crop
                                        )

                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(
                                                    brush = Brush.verticalGradient(
                                                        colors = listOf(
                                                            Color.Transparent,
                                                            Color.Black.copy(alpha = 0.2f)
                                                        ),
                                                        startY = 0f,
                                                        endY = Float.POSITIVE_INFINITY
                                                    )
                                                )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun startClassification(
    context: Context,
    lifecycleOwner: LifecycleOwner,
    coroutineScope: CoroutineScope,
    snackbarHostState: SnackbarHostState,
    imageRepository: ImageRepository,
    onClassificationStart: () -> Unit,
    onProgressUpdate: (Int, Int) -> Unit,
    onClassificationComplete: () -> Unit,
    onClassificationError: () -> Unit
) {
    onClassificationStart()

    coroutineScope.launch {
        try {
            val unclassifiedFolderExists = imageRepository.folderImages.value.containsKey("Unclassified")
            if (unclassifiedFolderExists) {
                try {
                    Log.d("FoldersScreen", "Removing Unclassified folder before classifying")
                    val sharedPrefs = context.getSharedPreferences("image_folders", Context.MODE_PRIVATE)
                    sharedPrefs.edit().putStringSet("Unclassified", emptySet()).apply()                } catch (e: Exception) {
                    Log.e("FoldersScreen", "Error removing Unclassified folder: ${e.message}")
                }
            }

            val workRequestId = ImageProcessingWorker.scheduleClassifyImages(context)

            val workManager = WorkManager.getInstance(context)
            workManager.getWorkInfoByIdLiveData(workRequestId).observe(lifecycleOwner) { workInfo ->
                if (workInfo != null) {
                    when (workInfo.state) {
                        WorkInfo.State.RUNNING -> {
                            val progress = workInfo.progress
                            val current = progress.getInt(ImageProcessingWorker.PROGRESS_CURRENT, 0)
                            val total = progress.getInt(ImageProcessingWorker.PROGRESS_TOTAL, 0)

                            onProgressUpdate(current, total)
                        }
                        WorkInfo.State.SUCCEEDED -> {
                            onClassificationComplete()
                        }
                        WorkInfo.State.FAILED -> {
                            onClassificationError()
                        }
                        WorkInfo.State.CANCELLED -> {
                            onClassificationError()
                        }
                        else -> {
                        }
                    }
                }
            }

            snackbarHostState.showSnackbar(
                message = context.getString(R.string.classification_started)
            )
        } catch (e: Exception) {
            Log.e("FoldersScreen", "Error starting classification: ${e.message}")
            onClassificationError()
        }
    }
}

@Composable
fun SpecialFolderCard(
    folder: FolderItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .height(90.dp)
            .shadow(
                elevation = 4.dp,
                shape = RoundedCornerShape(16.dp),
                ambientColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
            )
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(90.dp)
                    .background(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.tertiaryContainer,
                                MaterialTheme.colorScheme.tertiary.copy(alpha = 0.7f)
                            )
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = folder.icon,
                    contentDescription = null,
                    modifier = Modifier.size(36.dp),
                    tint = MaterialTheme.colorScheme.onTertiaryContainer
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 16.dp)
            ) {
                Text(
                    text = when (folder.id) {
                        "duplicates" -> stringResource(R.string.similar_images)
                        "daterange" -> stringResource(R.string.date_range)
                        else -> folder.name
                    },
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = when (folder.id) {
                        "duplicates" -> stringResource(R.string.find_duplicates)
                        "daterange" -> stringResource(R.string.filter_by_date)
                        else -> if (folder.imageCount > 0) "${folder.imageCount} ${stringResource(R.string.images_count)}"
                        else stringResource(R.string.no_images_short)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (folder.isSystemFolder) {
                Box(
                    modifier = Modifier
                        .padding(end = 16.dp)
                        .size(8.dp)
                        .background(
                            color = MaterialTheme.colorScheme.tertiary,
                            shape = CircleShape
                        )
                )
            }
        }
    }
}

@Composable
fun FolderCard(
    folder: FolderItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .height(90.dp)
            .shadow(
                elevation = 4.dp,
                shape = RoundedCornerShape(16.dp),
                ambientColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
            )
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (folder.thumbnailUrl != null) {
                Box(
                    modifier = Modifier
                        .size(90.dp)
                ) {
                    AsyncImage(
                        model = folder.thumbnailUrl,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.3f),
                                        Color.Transparent,
                                        Color.Black.copy(alpha = 0.3f)
                                    )
                                )
                            )
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .size(90.dp)
                        .background(
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.primaryContainer,
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
                                )
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = folder.icon,
                        contentDescription = null,
                        modifier = Modifier.size(36.dp),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 16.dp)
            ) {
                Text(
                    text = folderDisplayName(folder.name),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (folder.imageCount > 0)
                        "${folder.imageCount} " + stringResource(R.string.images_count)
                    else
                        stringResource(R.string.no_images_short),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (folder.isSystemFolder) {
                Box(
                    modifier = Modifier
                        .padding(end = 16.dp)
                        .size(8.dp)
                        .background(
                            color = MaterialTheme.colorScheme.tertiary,
                            shape = CircleShape
                        )
                )
            }
        }
    }
}

@Composable
private fun folderDisplayName(folderName: String): String {
    return when (folderName) {
        "Apuntes" -> stringResource(R.string.category_notes)
        "Brillo" -> stringResource(R.string.category_bright)
        "Oscuro" -> stringResource(R.string.category_dark)
        "Dedo" -> stringResource(R.string.category_finger)
        "Borrosa" -> stringResource(R.string.category_blurry)
        "Unclassified" -> stringResource(R.string.category_unclassified)
        else -> folderName
    }
}

private fun getFolderIcon(folderName: String): ImageVector {
    return when (folderName) {
        "Apuntes" -> Icons.Filled.TextFormat
        "Brillo" -> Icons.Filled.Star
        "Oscuro" -> Icons.Filled.DarkMode
        "Dedo" -> Icons.Filled.Fingerprint
        "Borrosa" -> Icons.Filled.BlurOn
        "Unclassified" -> Icons.Filled.QuestionMark
        else -> Icons.Filled.List
    }
}
