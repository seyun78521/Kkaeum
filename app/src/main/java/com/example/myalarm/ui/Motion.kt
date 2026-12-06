package com.example.myalarm.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.hypot

/*
 * 앱 전체에서 같이 쓰는 작은 애니메이션 모음.
 * 카운트다운·마무리 카드처럼 "통통 튀는" 느낌을 버튼, 카드, 목록에도 맞춰 준다.
 *
 * 주의: graphicsLayer(크기·위치 바꾸기)는 자기보다 "뒤에" 붙은 모양(clip, background …)에만 적용된다.
 * 그래서 bouncyClickable / riseIn / popIn / shake 는 Modifier 줄의 앞쪽(바깥 padding 다음)에 둔다.
 */

/** 눌렀을 때 퍼지는 옅은 회색 (검정 10%) */
private val PressFillColor = Color(0x1A000000)

/** 눌렀을 때 처음부터 채워져 있는 정도 (0~1). 클수록 모서리만 남은 채로 시작하고, 작을수록 작은 원에서 퍼진다. */
private const val PressFillStart = 0.6f

/** 원이 블록을 가득 채울 때까지 걸리는 시간(ms). 작을수록 빠르다. */
private const val PressFillMillis = 170

/** 회색이 투명에서 진해지는 시간(ms). 퍼지는 동안 같이 진해져서 번쩍이지 않고 부드럽게 나타난다. */
private const val PressFadeInMillis = 120

/** 손을 뗀 뒤 회색이 사라지는 시간(ms) */
private const val PressFadeOutMillis = 200

/**
 * 누른 자리에서 옅은 회색 원이 퍼져 나가 블록을 모서리까지 가득 채우고,
 * 손을 떼면 스르륵 사라진다 (눌렀다는 피드백).
 *
 * - 원은 [shape] 모양으로만 잘린다. 블록 전체를 clip 하지 않으므로 카드 그림자 같은 바깥 그림은 그대로다.
 * - 이 modifier 는 clickable 바로 앞에 붙여서, 누른 위치(pressPosition)와 좌표가 같게 한다.
 */
private fun Modifier.pressFill(
    source: InteractionSource,
    shape: Shape,
    color: Color
): Modifier = composed {
    val progress = remember { Animatable(0f) } // 0 → 1: 원이 퍼지는 정도
    val alpha = remember { Animatable(0f) }    // 1 → 0: 손을 떼면 사라지는 정도
    var center by remember { mutableStateOf(Offset.Zero) }

    LaunchedEffect(source) {
        var expand: Job? = null
        var fadeIn: Job? = null
        var fadeOut: Job? = null
        source.interactions.collect { interaction ->
            when (interaction) {
                is PressInteraction.Press -> {
                    expand?.cancel()
                    fadeIn?.cancel()
                    fadeOut?.cancel()
                    center = interaction.pressPosition
                    progress.snapTo(0f)
                    alpha.snapTo(0f)
                    expand = launch {
                        progress.animateTo(1f, tween(PressFillMillis, easing = LinearOutSlowInEasing))
                    }
                    fadeIn = launch { alpha.animateTo(1f, tween(PressFadeInMillis)) }
                }
                is PressInteraction.Release, is PressInteraction.Cancel -> {
                    val spreading = expand
                    val appearing = fadeIn
                    fadeOut?.cancel()
                    fadeOut = launch {
                        // 짧게 톡 눌러도 끝까지 퍼지고 진해진 다음에 사라진다
                        spreading?.join()
                        appearing?.join()
                        alpha.animateTo(0f, tween(PressFadeOutMillis))
                    }
                }
            }
        }
    }

    drawWithContent {
        drawContent()
        val a = alpha.value
        if (a > 0f) {
            val c = center
            // 누른 곳에서 가장 먼 모서리까지의 거리 = 블록을 가득 채우는 데 필요한 반지름
            val farthest = maxOf(
                hypot(c.x, c.y),
                hypot(size.width - c.x, c.y),
                hypot(c.x, size.height - c.y),
                hypot(size.width - c.x, size.height - c.y)
            )
            // 처음부터 거의 가득 찬(90%) 원으로 시작해서, 모서리 쪽만 마저 채워지는 느낌을 준다
            val start = farthest * PressFillStart
            val radius = start + (farthest - start) * progress.value
            val clipShape = when (val outline = shape.createOutline(size, layoutDirection, this)) {
                is Outline.Generic -> outline.path
                is Outline.Rounded -> Path().apply { addRoundRect(outline.roundRect) }
                is Outline.Rectangle -> Path().apply { addRect(outline.rect) }
            }
            clipPath(clipShape) {
                drawCircle(
                    color = color.copy(alpha = color.alpha * a),
                    radius = radius,
                    center = c
                )
            }
        }
    }
}

/**
 * 누르는 동안 살짝 작아졌다가 손을 떼면 통 튀어 돌아오는 클릭.
 * 여기에 누른 자리에서 회색 원이 퍼져 블록을 가득 채우는 효과가 더해져 "눌렀다"는 표시가 된다.
 *
 * @param shape 눌림 효과가 채울 블록의 모양. 블록의 clip 모양과 똑같이 맞춰 주면 모서리까지 딱 맞는다.
 * @param fillEffect false 로 두면 회색 눌림 효과를 끈다.
 */
fun Modifier.bouncyClickable(
    enabled: Boolean = true,
    pressedScale: Float = 0.94f,
    dampingRatio: Float = 0.45f, // 클수록 덜 튄다 (1f 이면 튀지 않음)
    role: Role? = Role.Button,
    shape: Shape = RoundedCornerShape(8.dp),
    fillEffect: Boolean = true, // false 면 회색 눌림 효과만 끈다 (이미 다른 눌림 표시가 있는 곳)
    onClick: () -> Unit
): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) pressedScale else 1f,
        animationSpec = spring(dampingRatio = dampingRatio, stiffness = 700f),
        label = "pressScale"
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .let { if (fillEffect) it.pressFill(source, shape, PressFillColor) else it }
        .clickable(
            interactionSource = source,
            indication = null,
            enabled = enabled,
            role = role,
            onClick = onClick
        )
}

/**
 * 크기는 그대로 두고 회색 눌림 효과만 있는 클릭 (펼쳐지는 카드처럼 통통 튀면 어색한 블록용).
 * 효과는 [bouncyClickable] 과 같다.
 */
fun Modifier.fillClickable(
    enabled: Boolean = true,
    role: Role? = null,
    shape: Shape,
    onClick: () -> Unit
): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    this
        .pressFill(source, shape, PressFillColor)
        .clickable(
            interactionSource = source,
            indication = null,
            enabled = enabled,
            role = role,
            onClick = onClick
        )
}

/** 처음 나타날 때 아래에서 살짝 떠오르며 서서히 보인다. delayMillis 로 목록을 차례차례 등장시킨다. */
fun Modifier.riseIn(delayMillis: Int = 0, distance: Dp = 18.dp): Modifier = composed {
    val progress = remember { Animatable(0f) }
    val distancePx = with(LocalDensity.current) { distance.toPx() }
    LaunchedEffect(Unit) {
        delay(delayMillis.toLong())
        progress.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessLow))
    }
    graphicsLayer {
        alpha = progress.value.coerceIn(0f, 1f)
        translationY = (1f - progress.value) * distancePx
    }
}

/** 처음 나타날 때 작게 있다가 톡 튀어나온다 (창, 결과 카드 등) */
fun Modifier.popIn(delayMillis: Int = 0, from: Float = 0.85f): Modifier = composed {
    val scale = remember { Animatable(from) }
    LaunchedEffect(Unit) {
        delay(delayMillis.toLong())
        scale.animateTo(
            1f,
            spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow)
        )
    }
    graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
        alpha = ((scale.value - from) / (1f - from)).coerceIn(0f, 1f)
    }
}

/** trigger 값이 바뀔 때마다 좌우로 도리도리 흔든다 (오답 표시). 0 이면 가만히 있다. */
fun Modifier.shake(trigger: Int): Modifier = composed {
    val offset = remember { Animatable(0f) }
    val density = LocalDensity.current.density
    LaunchedEffect(trigger) {
        if (trigger == 0) return@LaunchedEffect
        for (x in listOf(-10f, 10f, -7f, 7f, -3f, 0f)) {
            offset.animateTo(x, tween(45))
        }
    }
    graphicsLayer { translationX = offset.value * density }
}

/**
 * trigger 가 true 가 되는 순간 한 번 "뿅" 커졌다 돌아온다 (정답, 선택 등).
 * skipInitial = true 면 화면이 처음 그려질 때 이미 true 인 것은 튀지 않는다 (창을 열자마자 다 튀는 것 방지).
 */
fun Modifier.boing(trigger: Boolean, peak: Float = 1.06f, skipInitial: Boolean = true): Modifier = composed {
    val scale = remember { Animatable(1f) }
    var firstRun by remember { mutableStateOf(true) }
    LaunchedEffect(trigger) {
        val wasFirst = firstRun
        firstRun = false
        if (!trigger || (wasFirst && skipInitial)) return@LaunchedEffect
        scale.animateTo(peak, tween(110))
        scale.animateTo(1f, spring(dampingRatio = 0.35f, stiffness = 500f))
    }
    graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}
