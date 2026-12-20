package com.example.pic_grade

import com.example.pic_grade.ui.onboarding.OnboardingCarouselDialog
import com.example.pic_grade.ui.onboarding.OnboardingManager
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material3.BottomSheetScaffoldState
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.pic_grade.data.AppSettings
import com.example.pic_grade.data.getLanguageFlow
import com.example.pic_grade.data.getSpaceFreedFlow
import com.example.pic_grade.data.getThemeFlow
import com.example.pic_grade.navigation.PicgradeNavGraph
import com.example.pic_grade.navigation.Screen
import com.example.pic_grade.ui.drawer.DrawerContent
import com.example.pic_grade.ui.theme.PicgradeTheme
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.rememberMultiplePermissionsState
import com.google.accompanist.systemuicontroller.rememberSystemUiController
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.*

class MainActivity : ComponentActivity() {
    private val TAG = "MainActivity"
    private lateinit var appSettings: AppSettings

    companion object {
        private var instance: MainActivity? = null

        fun getInstance(): MainActivity? = instance
    }

    override fun attachBaseContext(newBase: Context) {
        val language = try {
            PicgradeApplication.currentLanguage
        } catch (e: Exception) {
            Log.e("MainActivity", "Error getting current language: ${e.message}")
            "es"
        }

        Log.d("MainActivity", "Setting language in attachBaseContext: $language")

        val locale = Locale(language)
        Locale.setDefault(locale)

        val config = Configuration(newBase.resources.configuration)
        config.setLocale(locale)

        super.attachBaseContext(newBase.createConfigurationContext(config))
    }

    fun getAppSettings(): AppSettings = appSettings

    @OptIn(ExperimentalPermissionsApi::class, ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        instance = this

        enableEdgeToEdge()
        setContent {
            val context = LocalContext.current

            val isDarkTheme by context.getThemeFlow().collectAsState(initial = false)
            val language by context.getLanguageFlow().collectAsState(initial = "es")
            val spaceFreed by context.getSpaceFreedFlow().collectAsState(initial = 0L)

            appSettings = remember {
                AppSettings(context).apply {
                    this.isDarkTheme = isDarkTheme
                    this.language = language
                    this.spaceFreed = spaceFreed

                    loadSettings()
                }
            }

            PicgradeTheme(darkTheme = appSettings.isDarkTheme) {
                val systemUiController = rememberSystemUiController()
                val useDarkIcons = !appSettings.isDarkTheme

                LaunchedEffect(appSettings.isDarkTheme) {
                    systemUiController.setSystemBarsColor(
                        color = Color.Transparent,
                        darkIcons = useDarkIcons
                    )
                }

                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    val snackbarHostState = remember { SnackbarHostState() }
                    val scope = rememberCoroutineScope()

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        if (!Environment.isExternalStorageManager()) {
                            LaunchedEffect(Unit) {
                                delay(500)
                                snackbarHostState.showSnackbar(
                                    message = "Storage access is required",
                                    actionLabel = "Grant"
                                )

                                val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
                                val uri = Uri.fromParts("package", packageName, null)
                                intent.data = uri
                                try {
                                    startActivity(intent)
                                } catch (e: Exception) {
                                    try {
                                        val allFilesIntent = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                                        startActivity(allFilesIntent)
                                    } catch (e: Exception) {
                                        Log.e(TAG, "Cannot request MANAGE_EXTERNAL_STORAGE: ${e.message}")
                                    }
                                }
                            }
                        }
                    }

                    val permissionsState = rememberMultiplePermissionsState(
                        permissions = listOf(
                            Manifest.permission.READ_EXTERNAL_STORAGE,
                            Manifest.permission.WRITE_EXTERNAL_STORAGE,
                            Manifest.permission.READ_MEDIA_IMAGES,
                            Manifest.permission.ACCESS_MEDIA_LOCATION,
                            Manifest.permission.MANAGE_DOCUMENTS,
                            Manifest.permission.CAMERA
                        )
                    )

                    LaunchedEffect(key1 = true) {
                        permissionsState.launchMultiplePermissionRequest()
                    }

                    PicgradeApp(
                        appSettings = appSettings,
                        snackbarHostState = snackbarHostState
                    )
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()

        if (instance === this) {
            instance = null
        }
    }
}

data class BottomNavItem(
    val route: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
    val contentDescription: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PicgradeApp(
    appSettings: AppSettings,
    snackbarHostState: SnackbarHostState
) {
    val navController = rememberNavController()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    var lastOpenedTime by rememberSaveable { mutableStateOf(0L) }

    val context = LocalContext.current
    val onboardingManager = remember { OnboardingManager.getInstance(context) }
    var showOnboarding by remember { mutableStateOf(!onboardingManager.hasSeenOnboarding()) }

    if (showOnboarding) {
        OnboardingCarouselDialog(
            onDismiss = {
                showOnboarding = false
                onboardingManager.setOnboardingSeen()
            },
            showSkipButton = true
        )
    }

    val navItems = listOf(
        BottomNavItem(
            route = Screen.Upscaler.createRoute(),
            icon = Icons.Filled.AutoAwesome,
            selectedIcon = Icons.Rounded.AutoAwesome,
            contentDescription = stringResource(R.string.nav_upscaler)
        ),
        BottomNavItem(
            route = Screen.Home.route,
            icon = Icons.Filled.Home,
            selectedIcon = Icons.Rounded.Home,
            contentDescription = stringResource(R.string.nav_home)
        ),
        BottomNavItem(
            route = Screen.Folders.route,
            icon = Icons.Filled.Folder,
            selectedIcon = Icons.Rounded.Folder,
            contentDescription = stringResource(R.string.nav_folders)
        )
    )

    val statusBarHeight = with(LocalDensity.current) {
        WindowInsets.statusBars.getTop(this).toDp()
    }

    val drawerProgress by animateFloatAsState(
        targetValue = if (drawerState.targetValue == DrawerValue.Open) 1f else 0f,
        animationSpec = tween(durationMillis = 300),
        label = "drawerProgress"
    )

    val scale = 1f - (0.05f * drawerProgress)
    val offsetX = 20.dp * drawerProgress

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                modifier = Modifier.padding(top = statusBarHeight),
                drawerContainerColor = MaterialTheme.colorScheme.surface,
                drawerContentColor = MaterialTheme.colorScheme.onSurface
            ) {
                DrawerContent(
                    onCloseDrawer = {
                        val currentTime = System.currentTimeMillis()
                        if (currentTime - lastOpenedTime > 300) {
                            lastOpenedTime = currentTime
                            scope.launch { drawerState.close() }
                        }
                    },
                    appSettings = appSettings
                )
            }
        }
    ) {
        Scaffold(
            modifier = Modifier.graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offsetX.toPx()

                shape = if (drawerProgress > 0) {
                    RoundedCornerShape((8 * drawerProgress).dp)
                } else {
                    RoundedCornerShape(0.dp)
                }
            },
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = stringResource(id = R.string.app_name),
                            style = MaterialTheme.typography.titleLarge
                        )
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = {
                                val currentTime = System.currentTimeMillis()
                                if (currentTime - lastOpenedTime > 300) {
                                    lastOpenedTime = currentTime
                                    scope.launch { drawerState.open() }
                                }
                            },
                            modifier = Modifier.padding(start = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Menu,
                                contentDescription = stringResource(R.string.menu)
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        titleContentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    windowInsets = WindowInsets(0.dp)
                )
            },
            bottomBar = {
                NavigationBar {
                    val navBackStackEntry by navController.currentBackStackEntryAsState()
                    val currentDestination = navBackStackEntry?.destination

                    navItems.forEach { item ->
                        val selected = currentDestination?.hierarchy?.any { it.route == item.route } == true

                        NavigationBarItem(
                            icon = {
                                Icon(
                                    imageVector = if (selected) item.selectedIcon else item.icon,
                                    contentDescription = item.contentDescription
                                )
                            },
                            selected = selected,
                            onClick = {
                                val route = if (item.route.startsWith(Screen.Upscaler.createRoute())) {
                                    Screen.Upscaler.createRoute()
                                } else {
                                    item.route
                                }

                                navController.navigate(route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        )
                    }
                }
            },
            snackbarHost = {
                SnackbarHost(hostState = snackbarHostState)
            }
        ) { innerPadding ->
            Box(modifier = Modifier.padding(innerPadding)) {
                AnimatedVisibility(
                    visible = true,
                    enter = fadeIn() + slideInVertically(
                        initialOffsetY = { it / 2 },
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioLowBouncy,
                            stiffness = Spring.StiffnessLow
                        )
                    ),
                    exit = fadeOut() + slideOutVertically()
                ) {
                    PicgradeNavGraph(navController = navController)
                }
            }
        }
    }
}
