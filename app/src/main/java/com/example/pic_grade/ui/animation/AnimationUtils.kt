package com.example.pic_grade.ui.animation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay

val fadeInWithScale = fadeIn(
    initialAlpha = 0f,
    animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing)
) + scaleIn(
    initialScale = 0.9f,
    animationSpec = spring(
        dampingRatio = Spring.DampingRatioLowBouncy,
        stiffness = Spring.StiffnessMediumLow
    )
)

val fadeOutWithScale = fadeOut(
    targetAlpha = 0f,
    animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing)
) + scaleOut(
    targetScale = 0.9f,
    animationSpec = tween(durationMillis = 200)
)

val slideInFromBottom = slideInVertically(
    initialOffsetY = { 100 },
    animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing)
) + fadeIn(initialAlpha = 0f)

val slideOutToBottom = slideOutVertically(
    targetOffsetY = { 100 },
    animationSpec = tween(durationMillis = 250, easing = FastOutSlowInEasing)
) + fadeOut()

val expandVerticallyAnimation = expandVertically(
    expandFrom = androidx.compose.ui.Alignment.Top,
    animationSpec = tween(durationMillis = 300)
) + fadeIn(initialAlpha = 0.3f)

val shrinkVerticallyAnimation = shrinkVertically(
    shrinkTowards = androidx.compose.ui.Alignment.Top,
    animationSpec = tween(durationMillis = 300)
) + fadeOut()

@Composable
fun FadeInWithScale(
    visible: Boolean,
    content: @Composable () -> Unit
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeInWithScale,
        exit = fadeOutWithScale
    ) {
        content()
    }
}

@Composable
fun SlideInFromBottom(
    visible: Boolean,
    content: @Composable () -> Unit
) {
    AnimatedVisibility(
        visible = visible,
        enter = slideInFromBottom,
        exit = slideOutToBottom
    ) {
        content()
    }
}

@Composable
fun ExpandableContent(
    visible: Boolean,
    content: @Composable () -> Unit
) {
    AnimatedVisibility(
        visible = visible,
        enter = expandVerticallyAnimation,
        exit = shrinkVerticallyAnimation
    ) {
        content()
    }
}

fun Modifier.bounceClickable(
    interactionSource: MutableInteractionSource? = null,
    enabled: Boolean = true,
    onClick: () -> Unit
): Modifier = composed {
    var isPressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.92f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        )
    )

    this
        .scale(scale)
        .clickable(
            interactionSource = interactionSource ?: remember { MutableInteractionSource() },
            indication = null,
            enabled = enabled,
            onClick = {
                isPressed = true
                onClick()
            }
        )
        .composed {
            if (isPressed) {
                LaunchedEffect(true) {
                    delay(100)
                    isPressed = false
                }
            }
            this
        }
}

fun Modifier.pulsateAnimation(pulseEnabled: Boolean = true): Modifier = composed {
    val infiniteTransition = rememberInfiniteTransition(label = "pulsate")
    val scale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulsate scale"
    )

    this.graphicsLayer {
        scaleX = if (pulseEnabled) scale else 1f
        scaleY = if (pulseEnabled) scale else 1f
    }
}
