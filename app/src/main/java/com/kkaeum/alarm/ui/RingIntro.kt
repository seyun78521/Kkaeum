package com.kkaeum.alarm.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 오른쪽 끝까지 밀어야 시작되는 버튼.
 * 85% 넘게 밀고 손을 떼면 onComplete, 아니면 처음 자리로 미끄러져 돌아간다.
 */
@Composable
private fun SwipeToStart(enabled: Boolean, onComplete: () -> Unit) {
    val density = LocalDensity.current
    val thumbSize = 56.dp
    val thumbPx = with(density) { thumbSize.toPx() }
    var trackPx by remember { mutableIntStateOf(0) }
    val maxOffset = (trackPx - thumbPx).coerceAtLeast(0f)
    var dragX by remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(enabled) { if (enabled) dragX = 0f }

    val fraction = if (maxOffset > 0f) dragX / maxOffset else 0f
    val dragState = rememberDraggableState { delta ->
        dragX = (dragX + delta).coerceIn(0f, maxOffset)
    }

    Box(
        Modifier
            .fillMaxWidth()
            .height(64.dp)
            .clip(RoundedCornerShape(32.dp))
            .background(WakeColors.Mint)
            .padding(4.dp)
            .onSizeChanged { trackPx = it.width },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .width(with(density) { (dragX + thumbPx).toDp() })
                .clip(RoundedCornerShape(28.dp))
                .background(WakeColors.Green.copy(alpha = 0.18f))
        )
        WText(
            "밀어서 문제 듣기  ›››", 14, color = WakeColors.GreenDark, weight = FontWeight.Bold,
            align = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = thumbSize)
                .alpha((1f - fraction * 1.6f).coerceIn(0f, 1f))
        )
        Box(
            Modifier
                .offset { IntOffset(dragX.roundToInt(), 0) }
                .size(thumbSize)
                .clip(CircleShape)
                .background(WakeColors.Green)
                .draggable(
                    state = dragState,
                    orientation = Orientation.Horizontal,
                    enabled = enabled,
                    onDragStopped = {
                        if (maxOffset > 0f && dragX >= maxOffset * 0.85f) {
                            dragX = maxOffset
                            onComplete()
                        } else {
                            scope.launch {
                                animate(dragX, 0f, animationSpec = spring(dampingRatio = 0.6f)) { v, _ -> dragX = v }
                            }
                        }
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            WIcon(IconName.Chevron, 24.dp, Color.White)
        }
    }
}

/**
 * "준비됐나요?" 창.
 * counting = false: 밀어서 시작하기를 기다린다 (알람 소리 울리는 중)
 * counting = true : 3 → 2 → 1 숫자가 작게 튀어나왔다가 옆으로 지나간다. 끝나면 onFinished.
 */
@Composable
internal fun CountdownCard(
    title: String,
    counting: Boolean,
    onReady: () -> Unit,
    onFinished: () -> Unit
) {
    // 0 = 아직 숫자 없음
    var number by remember { mutableIntStateOf(0) }

    LaunchedEffect(counting) {
        if (!counting) {
            number = 0
            return@LaunchedEffect
        }
        delay(300)
        for (n in 3 downTo 1) {
            number = n
            delay(900)
        }
        number = -1 // "시작!"
        delay(700)
        onFinished()
    }

    val popIn = remember { Animatable(0.85f) }
    LaunchedEffect(Unit) {
        popIn.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow))
    }

    RingDim {
        Column(
            Modifier
                .padding(20.dp)
                .fillMaxWidth()
                .graphicsLayer {
                    scaleX = popIn.value
                    scaleY = popIn.value
                    alpha = ((popIn.value - 0.85f) / 0.15f).coerceIn(0f, 1f)
                }
                .clip(RoundedCornerShape(28.dp))
                .background(Color.White)
                .padding(horizontal = 28.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            WText(
                title, 13, color = WakeColors.Green, weight = FontWeight.Bold,
                align = TextAlign.Center
            )
            WText(
                "준비됐나요?", 26, weight = FontWeight.ExtraBold,
                align = TextAlign.Center, modifier = Modifier.padding(top = 8.dp)
            )
            WText(
                if (counting) "곧 영어 문제를 읽어 드릴게요.\n잘 들어 보세요!"
                else "밀어서 시작하면 알람이 멈추고\n영어 문제를 소리로 읽어 드려요.",
                14, color = WakeColors.Subtle, align = TextAlign.Center, lineHeight = 22.sp,
                modifier = Modifier.padding(top = 8.dp)
            )

            Box(
                Modifier
                    .padding(top = 24.dp)
                    .size(150.dp),
                contentAlignment = Alignment.Center
            ) {
                PulseRings(active = !counting)

                if (!counting) {
                    RingingBell()
                } else {
                    AnimatedContent(
                        targetState = number,
                        transitionSpec = {
                            (scaleIn(
                                initialScale = 0.3f,
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                    stiffness = Spring.StiffnessMedium
                                )
                            ) + fadeIn(tween(150))) togetherWith
                                    (scaleOut(
                                        targetScale = 0.3f,
                                        animationSpec = tween(220, easing = FastOutSlowInEasing)
                                    ) + fadeOut(tween(200))) using
                                    // 튀어나오며 커진 숫자가 칸 경계에서 잘리지 않게 한다
                                    SizeTransform(clip = false)
                        },
                        label = "countdown"
                    ) { n ->
                        Box(
                            Modifier
                                .size(120.dp)
                                .clip(CircleShape)
                                .background(if (n == 0) Color.Transparent else WakeColors.Green),
                            contentAlignment = Alignment.Center
                        ) {
                            when {
                                n > 0 -> WText(
                                    n.toString(), 60, color = Color.White,
                                    weight = FontWeight.ExtraBold, align = TextAlign.Center
                                )

                                n < 0 -> WText(
                                    "시작!", 30, color = Color.White,
                                    weight = FontWeight.ExtraBold, align = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            }

            // 밀기 버튼 자리는 카운트다운 중에도 유지해서 창 크기가 흔들리지 않게 한다
            Box(
                Modifier
                    .padding(top = 24.dp)
                    .fillMaxWidth()
                    .alpha(if (counting) 0f else 1f)
            ) {
                SwipeToStart(enabled = !counting, onComplete = onReady)
            }
        }
    }
}

/** 가운데에서 퍼져 나가는 동그라미 물결 (알람이 울리는 느낌) */
@Composable
private fun PulseRings(active: Boolean) {
    val transition = rememberInfiniteTransition(label = "pulse")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1600, easing = LinearEasing), RepeatMode.Restart),
        label = "pulseProgress"
    )
    if (!active) return
    listOf(0f, 0.5f).forEach { offset ->
        val p = (progress + offset) % 1f
        Box(
            Modifier
                .size(150.dp)
                .scale(0.55f + 0.45f * p)
                .alpha(0.35f * (1f - p))
                .clip(CircleShape)
                .background(WakeColors.Green)
        )
    }
}

/** 좌우로 살짝 흔들리는 알람 아이콘 */
@Composable
private fun RingingBell() {
    val transition = rememberInfiniteTransition(label = "bell")
    val angle by transition.animateFloat(
        initialValue = -12f,
        targetValue = 12f,
        animationSpec = infiniteRepeatable(tween(140, easing = LinearEasing), RepeatMode.Reverse),
        label = "bellAngle"
    )
    Box(
        Modifier
            .size(84.dp)
            .graphicsLayer { rotationZ = angle }
            .clip(CircleShape)
            .background(WakeColors.Green),
        contentAlignment = Alignment.Center
    ) {
        WIcon(IconName.Alarm, 40.dp, Color.White)
    }
}
