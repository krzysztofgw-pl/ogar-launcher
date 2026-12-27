package com.kgwlabs.ogar.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private const val FLING_PX_PER_SECOND = 800f
private const val OPENING_THRESHOLD = 0.2f
private const val SWIPE_DOWN_DP = 48

/** How far the drawer has slid over the home screens: 0 is closed, 1 is open. */
@Stable
class DrawerSlide(initiallyOpen: Boolean = false) {
    var value by mutableFloatStateOf(if (initiallyOpen) 1f else 0f)
        private set
    /** Where the drawer is or is going to. */
    var isOpen by mutableStateOf(initiallyOpen)
        private set
    var heightPx = 1
    private var animation: Job? = null

    fun drag(deltaPx: Float) {
        animation?.cancel()
        value = (value - deltaPx / heightPx).coerceIn(0f, 1f)
    }

    fun settle(scope: CoroutineScope, velocityY: Float) {
        val threshold = if (isOpen) 1 - OPENING_THRESHOLD else OPENING_THRESHOLD
        when {
            velocityY < -FLING_PX_PER_SECOND -> animateTo(scope, true)
            velocityY > FLING_PX_PER_SECOND -> animateTo(scope, false)
            else -> animateTo(scope, value > threshold)
        }
    }

    fun animateTo(scope: CoroutineScope, open: Boolean) {
        animation?.cancel()
        isOpen = open
        animation = scope.launch {
            animate(value, if (open) 1f else 0f, animationSpec = spring(stiffness = 500f)) { now, _ ->
                value = now.coerceIn(0f, 1f)
            }
        }
    }

    fun closeAtOnce() {
        animation?.cancel()
        isOpen = false
        value = 0f
    }

    companion object {
        val Saver = Saver<DrawerSlide, Boolean>({ it.isOpen }, { DrawerSlide(it) })
    }
}

/** The Home button was pressed. [wasVisible] tells apart coming back from another app. */
class HomePress(val wasVisible: Boolean)

/** Home screens with the drawer that slides over them from the bottom. */
@Composable
fun HomeShell(
    slide: DrawerSlide,
    homePress: HomePress?,
    canSwipe: () -> Boolean,
    onSwipeDown: (() -> Unit)?,
    home: @Composable (onOpenDrawer: () -> Unit) -> Unit,
    /** [pullDown] belongs on the list that closes the drawer when it is pulled past its top. */
    drawer: @Composable (isVisible: Boolean, pullDown: Modifier) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current

    LaunchedEffect(homePress) {
        if (homePress == null) return@LaunchedEffect
        if (homePress.wasVisible) slide.animateTo(scope, false) else slide.closeAtOnce()
    }
    LaunchedEffect(slide.isOpen) { if (!slide.isOpen) focusManager.clearFocus() }

    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged { slide.heightPx = it.height.coerceAtLeast(1) },
    ) {
        Box(
            Modifier
                .placedWhen { slide.value < 1f }
                .graphicsLayer { alpha = (1 - slide.value * 2).coerceIn(0f, 1f) }
                .swipes(slide, scope, canSwipe, onSwipeDown),
        ) {
            home { slide.animateTo(scope, true) }
        }
        // Stays ready below the screen, so that it can follow the finger without a delay.
        Box(
            Modifier
                .placedWhen { slide.value > 0f }
                .graphicsLayer {
                    translationY = (1 - slide.value) * size.height
                    alpha = (slide.value * 2).coerceIn(0f, 1f)
                },
        ) {
            BackHandler(enabled = slide.isOpen) { slide.animateTo(scope, false) }
            drawer(slide.isOpen, Modifier.nestedScroll(remember(slide, scope) { PullDown(slide, scope) }))
        }
    }
}

/** What is not placed is also not drawn, touched or read aloud, but keeps its state. */
private fun Modifier.placedWhen(isPlaced: () -> Boolean) = layout { measurable, constraints ->
    val content = measurable.measure(constraints)
    layout(content.width, content.height) { if (isPlaced()) content.place(0, 0) }
}

/** Up opens the drawer, following the finger. Down does what the user has chosen. */
@Composable
private fun Modifier.swipes(
    slide: DrawerSlide,
    scope: CoroutineScope,
    canSwipe: () -> Boolean,
    onSwipeDown: (() -> Unit)?,
): Modifier {
    val latestCanSwipe by rememberUpdatedState(canSwipe)
    val latestOnSwipeDown by rememberUpdatedState(onSwipeDown)
    return pointerInput(slide) {
        awaitEachGesture {
            // Widgets take every touch, so also the taken ones count.
            val down = awaitFirstDown(requireUnconsumed = false)
            var isDownwards = false
            val start = awaitVerticalTouchSlopOrCancellation(down.id) { change, over ->
                isDownwards = over > 0
                if (latestCanSwipe() && (!isDownwards || latestOnSwipeDown != null)) change.consume()
            } ?: return@awaitEachGesture
            if (isDownwards) {
                var isDone = false
                verticalDrag(start.id) { change ->
                    change.consume()
                    if (!isDone && change.position.y - down.position.y > SWIPE_DOWN_DP.dp.toPx()) {
                        isDone = true
                        latestOnSwipeDown?.invoke()
                    }
                }
                return@awaitEachGesture
            }
            val tracker = VelocityTracker()
            tracker.addPointerInputChange(start)
            verticalDrag(start.id) { change ->
                tracker.addPointerInputChange(change)
                val delta = change.positionChange().y
                change.consume()
                slide.drag(delta)
            }
            slide.settle(scope, tracker.calculateVelocity().y)
        }
    }
}

/** Pulls the drawer down once its list has reached the top. */
private class PullDown(private val slide: DrawerSlide, private val scope: CoroutineScope) : NestedScrollConnection {
    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (slide.value >= 1f || source != NestedScrollSource.UserInput) return Offset.Zero
        slide.drag(available.y)
        return Offset(0f, available.y)
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (available.y <= 0 || source != NestedScrollSource.UserInput) return Offset.Zero
        slide.drag(available.y)
        return Offset(0f, available.y)
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (slide.value >= 1f) return Velocity.Zero
        slide.settle(scope, available.y)
        return available
    }
}
