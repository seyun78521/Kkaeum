package com.example.myalarm.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.tween
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** 웹 화면(깨움)에서 쓰던 색을 그대로 옮긴 팔레트 */
object WakeColors {
    val Ivory = Color(0xFFFFFAF0)
    val IvoryMuted = Color(0xFFF6EFDF)
    val IvoryDeep = Color(0xFFE9DFCC)

    val Green = Color(0xFF15966A)
    val GreenDark = Color(0xFF0F7F59)
    val GreenBright = Color(0xFF27A878)
    val Deep = Color(0xFF173D30)
    val LightMint = Color(0xFFB9D4C9)

    val Ink = Color(0xFF1D2924)
    val Muted = Color(0xFF8A9891)
    val Subtle = Color(0xFF6F7D76)

    val Border = Color(0xFFE7E1D5)
    val BorderMint = Color(0xFFE4ECE8)
    val Divider = Color(0xFFEDF1EF)

    val Mint = Color(0xFFE8F6F0)
    val MintSoft = Color(0xFFF1F7F4)

    val Red = Color(0xFFE06454)
    val RedDark = Color(0xFFC65345)
    val RedBg = Color(0xFFFFF0ED)

    val Blue = Color(0xFF5771BB)
    val BlueBg = Color(0xFFEAF0FF)
    val Amber = Color(0xFF9A6D25)

    val ToggleOff = Color(0xFFD8D6E0)
}

/** 처음에 빠르게 움직이다 끝에서 부드럽게 멈추는 곡선 (앱을 열고 닫을 때의 느낌) */
val LaunchEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

/**
 * 시트가 올라오고 내려갈 때의 움직임. 머티리얼 기본값은 스프링이라 끝에서 오래 끌리는데,
 * 여기서는 시간이 정해진 부드러운 곡선(위 [LaunchEasing])으로 바꾼다.
 * ModalBottomSheet 가 테마의 motionScheme 에서 이 값을 가져가므로, 앱의 모든 시트에 한 번에 적용된다.
 * (위치·크기가 바뀌는 움직임(spatial)만 바꾸고, 색·투명도 같은 나머지는 머티리얼 기본값 그대로다)
 *
 * 시트 속도를 바꾸려면 아래 숫자(ms)만 고치면 된다.
 */
private val WakeMotion: MotionScheme = object : MotionScheme by MotionScheme.standard() {
    override fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> = tween(360, easing = LaunchEasing)
    override fun <T> fastSpatialSpec(): FiniteAnimationSpec<T> = tween(300, easing = LaunchEasing)
    override fun <T> slowSpatialSpec(): FiniteAnimationSpec<T> = tween(460, easing = LaunchEasing)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WakeTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = WakeColors.Green,
            onPrimary = Color.White,
            background = WakeColors.Ivory,
            onBackground = WakeColors.Ink,
            surface = Color.White,
            onSurface = WakeColors.Ink
        ),
        motionScheme = WakeMotion,
        content = content
    )
}
