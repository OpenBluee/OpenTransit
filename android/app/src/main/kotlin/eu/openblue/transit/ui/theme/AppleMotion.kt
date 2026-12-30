package eu.openblue.transit.ui.theme

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize

/**
 * Apple / iOS-inspired fluid spring motion system for OpenTransit.
 * Critically damped & responsive springs — zero sluggishness, silky deceleration.
 */
object AppleMotion {
    /** iOS UINavigationController horizontal push/pop spring */
    val PushSlideSpec = spring<IntOffset>(
        dampingRatio = 0.88f,
        stiffness = 420f
    )

    /** iOS sheet / modal vertical slide spring */
    val ModalSlideSpec = spring<IntOffset>(
        dampingRatio = 0.90f,
        stiffness = 380f
    )

    /** Smooth spring for expanding cards / accordions */
    val SizeSpringSpec = spring<IntSize>(
        dampingRatio = 0.86f,
        stiffness = 440f
    )

    /** Tactile rubbery press-down scale spring */
    val PressSpringSpec = spring<Float>(
        dampingRatio = 0.62f,
        stiffness = 560f
    )

    /** Bottom tab icon bounce spring */
    val TabBounceSpec = spring<Float>(
        dampingRatio = 0.66f,
        stiffness = 460f
    )

    /** Background depth scale when a modal/pushed screen covers it */
    val DepthScaleSpec = spring<Float>(
        dampingRatio = 0.90f,
        stiffness = 390f
    )

    val FastFadeSpec = tween<Float>(
        durationMillis = 200,
        easing = FastOutSlowInEasing
    )
}

/**
 * iOS-style horizontal push/pop screen transition (slides in from right, pops to right).
 */
@Composable
fun ApplePushScreen(
    visible: Boolean,
    content: @Composable () -> Unit
) {
    AnimatedVisibility(
        visible = visible,
        enter = slideInHorizontally(
            initialOffsetX = { fullWidth -> fullWidth },
            animationSpec = AppleMotion.PushSlideSpec
        ) + fadeIn(animationSpec = AppleMotion.FastFadeSpec, initialAlpha = 0.85f),
        exit = slideOutHorizontally(
            targetOffsetX = { fullWidth -> fullWidth },
            animationSpec = AppleMotion.PushSlideSpec
        ) + fadeOut(animationSpec = AppleMotion.FastFadeSpec, targetAlpha = 0.85f)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            content()
        }
    }
}

/**
 * iOS-style push/pop transition for nullable screen states (e.g. TripDetail, ConnectionInfo).
 * Keeps the last non-null value alive while animating out so the pop transition is silky smooth.
 */
@Composable
fun <T : Any> ApplePushOverlay(
    targetState: T?,
    content: @Composable (T) -> Unit
) {
    var cached by remember { mutableStateOf(targetState) }
    if (targetState != null) {
        cached = targetState
    }
    AnimatedVisibility(
        visible = targetState != null,
        enter = slideInHorizontally(
            initialOffsetX = { fullWidth -> fullWidth },
            animationSpec = AppleMotion.PushSlideSpec
        ) + fadeIn(animationSpec = AppleMotion.FastFadeSpec, initialAlpha = 0.85f),
        exit = slideOutHorizontally(
            targetOffsetX = { fullWidth -> fullWidth },
            animationSpec = AppleMotion.PushSlideSpec
        ) + fadeOut(animationSpec = AppleMotion.FastFadeSpec, targetAlpha = 0.85f)
    ) {
        val current = cached
        if (current != null) {
            Box(modifier = Modifier.fillMaxSize()) {
                content(current)
            }
        }
    }
}

/**
 * iOS-style sheet / modal presentation (slides smoothly up from bottom with subtle scale).
 */
@Composable
fun AppleModalScreen(
    visible: Boolean,
    content: @Composable () -> Unit
) {
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(
            initialOffsetY = { fullHeight -> fullHeight },
            animationSpec = AppleMotion.ModalSlideSpec
        ) + fadeIn(animationSpec = AppleMotion.FastFadeSpec, initialAlpha = 0.9f),
        exit = slideOutVertically(
            targetOffsetY = { fullHeight -> fullHeight },
            animationSpec = AppleMotion.ModalSlideSpec
        ) + fadeOut(animationSpec = AppleMotion.FastFadeSpec, targetAlpha = 0.9f)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            content()
        }
    }
}

/**
 * iOS-style popover bloom animation (for floating autocomplete dropdowns, menus, etc.).
 */
@Composable
fun ApplePopoverBloom(
    content: @Composable () -> Unit
) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    AnimatedVisibility(
        visible = shown,
        enter = scaleIn(
            initialScale = 0.94f,
            transformOrigin = TransformOrigin(0.5f, 0f),
            animationSpec = spring(dampingRatio = 0.78f, stiffness = 520f)
        ) + fadeIn(animationSpec = tween(150, easing = FastOutSlowInEasing)),
        exit = scaleOut(
            targetScale = 0.96f,
            transformOrigin = TransformOrigin(0.5f, 0f),
            animationSpec = tween(120)
        ) + fadeOut(animationSpec = tween(120))
    ) {
        content()
    }
}

/**
 * Tactile Apple-style press-down spring scale (squishes smoothly to 0.965x when touched).
 */
fun Modifier.applePressable(
    pressedScale: Float = 0.965f,
    enabled: Boolean = true,
    onClick: () -> Unit
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) pressedScale else 1f,
        animationSpec = AppleMotion.PressSpringSpec,
        label = "applePressScale"
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            onClick = onClick
        )
}

