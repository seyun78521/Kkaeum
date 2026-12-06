package com.example.myalarm.ui

import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import com.example.myalarm.Problem
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.util.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myalarm.AlarmItem
import com.example.myalarm.AlarmRing
import com.example.myalarm.AppStore
import com.example.myalarm.Difficulty
import com.example.myalarm.ProblemGenerator
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class SettingsPanel { Permissions, Groups, Problems, Upload, Shared }

/** 문제 연습 설정 (문제 탭에서 시작) */
data class PracticeConfig(
    val title: String,
    val difficulty: Difficulty,
    val count: Int,
    val customProblems: List<Problem>? = null,
    /** true 면 알람처럼 소리로 읽어 주는 듣기 연습 화면으로 푼다 (랜덤 문제) */
    val listening: Boolean = false
)

/** 정확한 알람 권한이 없으면 설정 화면으로 보내고 false 를 돌려준다. */
fun ensureExactAlarmPermission(context: Context): Boolean {
    val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !manager.canScheduleExactAlarms()) {
        Toast.makeText(context, "정확한 알람 권한을 허용해 주세요.", Toast.LENGTH_LONG).show()
        context.startActivity(
            Intent(
                Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                Uri.parse("package:${context.packageName}")
            )
        )
        return false
    }
    return true
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WakeApp(state: AppState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val pagerState = rememberPagerState(initialPage = 0) { 4 }
    val currentTab = pagerState.currentPage

    var selectedId by rememberSaveable { mutableStateOf<Int?>(null) }
    var showAdd by remember { mutableStateOf(false) }
    var showNotifications by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }
    var panel by remember { mutableStateOf<SettingsPanel?>(null) }
    var showScanner by remember { mutableStateOf(false) }
    var practice by remember { mutableStateOf<PracticeConfig?>(null) }

    val selected = state.alarms.firstOrNull { it.id == selectedId }

    // 알람을 지워서 설정 화면이 닫히는 동안에도 마지막 알람을 보여 주기 위해 기억해 둔다
    var lastSelected by remember { mutableStateOf<AlarmItem?>(null) }
    SideEffect { if (selected != null) lastSelected = selected }

    // 알람 설정 시트. 닫을 때 아래로 내려가는 애니메이션을 보여 주려고 상태를 여기서 들고 있는다.
    val detailSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    /** 설정 시트를 아래로 내리고 나서 선택을 지운다 (바로 지우면 내려가는 모습 없이 사라진다) */
    fun closeDetail() {
        scope.launch { detailSheetState.hide() }.invokeOnCompletion { selectedId = null }
    }

    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            state.tick()
        }
    }

    BackHandler(enabled = practice != null) { practice = null }
    BackHandler(enabled = practice == null && selectedId == null && currentTab != 0) {
        scope.launch { pagerState.animateScrollToPage(0) }
    }

    /** 시간·이름·요일 같은 설정 변경 (저장 + 알람 다시 예약) */
    fun change(alarm: AlarmItem) {
        state.update(alarm)
    }

    /** 알람 켜기/끄기. 켤 때만 알람 권한을 확인한다 */
    fun toggleAlarm(id: Int) {
        state.toggle(id)
        if (state.alarms.firstOrNull { it.id == id }?.enabled == true) {
            ensureExactAlarmPermission(context)
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(WakeColors.Ivory)
    ) {
        Column(Modifier.fillMaxSize()) {
            Header(
                tab = currentTab,
                hasNotice = state.alarms.any { it.enabled } || state.sharedProblems.isNotEmpty(),
                now = state.now,
                onBell = { showNotifications = true }
            )

            Box(Modifier.weight(1f)) {
                // 설정 화면이 위를 덮어도 목록은 그대로 둔다(스크롤 위치 유지, 목록 등장 효과가 다시 나오지 않게).
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize()
                ) { page ->
                    val scroll = rememberScrollState()
                    // 내용이 화면보다 짧은 탭(설정 등)도 끝에서 늘어나는 효과가 나오게, 내용 높이를 화면보다 1dp 크게 잡는다.
                    // (스크롤할 길이가 조금이라도 있어야 안드로이드가 끝에서 늘어나는 효과를 보여 준다. 1dp 라서 눈에는 안 보인다)
                    BoxWithConstraints(Modifier.fillMaxSize()) {
                    val viewportHeight = maxHeight
                    Column(
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(scroll)
                            .heightIn(min = viewportHeight + 1.dp)
                            .padding(horizontal = 20.dp)
                            .padding(bottom = ListBottomPadding)
                    ) {
                        when (page) {
                            0 -> AlarmsTab(
                                state = state,
                                onOpen = { selectedId = it },
                                onAdd = { showAdd = true },
                                onToggle = { toggleAlarm(it) },
                                onToggleAll = { on ->
                                    state.setAllEnabled(on)
                                    if (on) ensureExactAlarmPermission(context)
                                }
                            )

                            1 -> ProblemsTab(
                                state = state,
                                onOpenSaved = { panel = SettingsPanel.Problems },
                                onOpenUpload = { panel = SettingsPanel.Upload },
                                onOpenShared = { panel = SettingsPanel.Shared },
                                onPractice = { practice = it }
                            )

                            2 -> HistoryTab(state)

                            3 -> SettingsTab(
                                state = state,
                                onOpenPanel = { panel = it }
                            )
                        }
                    }
                    }
                }

                // 목록이 아래 메뉴에서 딱 잘려 보이지 않게, 아래끝을 배경색으로 서서히 흐리게 한다.
                // (터치는 막지 않는다)
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(BottomFadeHeight)
                        .background(
                            Brush.verticalGradient(
                                listOf(WakeColors.Ivory.copy(alpha = 0f), WakeColors.Ivory)
                            )
                        )
                )
            }

            // 설정 화면이 이 위를 덮으므로 아래 메뉴는 그대로 둔다 (사라지게 하면 아래 목록이 같이 움직인다)
            BottomNav(
                tab = currentTab,
                onTab = { target ->
                    scope.launch { pagerState.animateScrollToPage(target) }
                }
            )
        }

        // 카메라 버튼: 아래 메뉴 위로 튀어나오게 따로 얹는다. 메뉴 안에 두면 메뉴 밖으로 나간 윗부분은
        // 터치가 안 되고, 튀어나온 높이만큼 메뉴 영역이 커져 버튼 좌우 빈 공간이 두꺼워지기 때문이다.
        CameraButton(
            onClick = { showScanner = true },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = CameraButtonBottomOffset)
        )

        // ---------- 알람 설정: 아래에서 올라오는 시트 ----------
        // 알람을 지워서 닫히는 동안에도 마지막 알람을 보여 주려고 lastSelected 를 쓴다
        val detailAlarm = selected ?: lastSelected
        if (selectedId != null && detailAlarm != null) {
            ModalBottomSheet(
                onDismissRequest = { selectedId = null },
                sheetState = detailSheetState,
                containerColor = WakeColors.Ivory,
                dragHandle = null // 위의 손잡이 바는 없앤다 (모서리는 다른 시트와 같은 기본 모양)
            ) {
                Column(
                    Modifier
                        // 다른 시트(93%)와 달리 올라올 수 있는 가장 높이(상태바 바로 아래)까지 채운다.
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp)
                        .padding(top = 20.dp) // 손잡이가 있던 자리
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(bottom = 24.dp)
                ) {
                    DetailHeader(
                        alarm = detailAlarm,
                        onClose = { closeDetail() },
                        onToggle = { if (selected != null) toggleAlarm(detailAlarm.id) }
                    )
                    AlarmDetail(
                        alarm = detailAlarm,
                        onChange = { change(it) },
                        onAskDelete = { showDelete = true }
                    )
                }
            }
        }

        // ---------- 팝업들 ----------
        if (showNotifications) {
            NotificationDialog(state = state, onDismiss = { showNotifications = false })
        }

        if (showAdd) {
            AddAlarmDialog(
                nextId = state.nextId(),
                onDismiss = { showAdd = false },
                onSave = { alarm ->
                    state.add(alarm)
                    ensureExactAlarmPermission(context)
                    showAdd = false
                }
            )
        }

        if (showDelete && selected != null) {
            DeleteAlarmDialog(
                alarm = selected,
                onCancel = { showDelete = false },
                onConfirm = {
                    state.delete(selected.id)
                    showDelete = false
                    closeDetail()
                }
            )
        }

        panel?.let { current ->
            SettingsSheet(panel = current, state = state, onDismiss = { panel = null })
        }

        if (showScanner) {
            ScannerSheet(
                state = state,
                onDismiss = { showScanner = false },
                onOpenProblems = {
                    showScanner = false
                    scope.launch { pagerState.animateScrollToPage(1) }
                }
            )
        }

        practice?.takeIf { it.listening }?.let { config ->
            ListeningPracticeScreen(
                problems = config.customProblems.orEmpty(),
                onClose = {
                    practice = null
                    state.reload()
                }
            )
        }

        practice?.takeIf { !it.listening }?.let { config ->
            val problems = remember(config, state.questions.size) {
                config.customProblems
                    ?: ProblemGenerator.savedProblems(state.questions, config.count)
            }
            ChallengeScreen(
                ringing = false,
                heading = "WARM UP",
                title = config.title,
                subtitle = null,
                problems = problems,
                onClose = { practice = null },
                onProblemDone = { problem, firstWrong ->
                    AppStore.recordProblemResult(context.applicationContext, problem, firstWrong)
                },
                onFinished = {
                    practice = null
                    state.reload()
                }
            )
        }

        // ---------- 알람 문제 창 (메인 화면 위에 가장 위로 뜬다) ----------
        state.ringingAlarmId?.let { alarmId ->
            AlarmRingOverlay(
                alarmId = alarmId,
                onDone = {
                    state.ringingAlarmId = null
                    (context as? android.app.Activity)?.let { activity ->
                        // 화면이 다시 만들어져도 문제 창이 또 뜨지 않게 표시를 지운다
                        activity.intent?.removeExtra(AlarmRing.EXTRA_ALARM_ID)
                        // 평소에는 잠금 화면 위에 뜨지 않게 되돌린다
                        AlarmRing.showOverLockScreen(activity, false)
                    }
                    state.reload()
                }
            )
        }
    }
}

@Composable
private fun Header(
    tab: Int,
    hasNotice: Boolean,
    now: Long,
    onBell: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            val dateText = SimpleDateFormat("M월 d일 EEEE", Locale.KOREAN).apply {
                timeZone = com.example.myalarm.AlarmScheduler.koreaTimeZone
            }.format(Date(now))
            val hour = java.util.Calendar.getInstance(
                com.example.myalarm.AlarmScheduler.koreaTimeZone
            ).apply { timeInMillis = now }.get(java.util.Calendar.HOUR_OF_DAY)
            val greeting = when {
                hour < 12 -> "좋은 아침이에요"
                hour < 18 -> "좋은 오후예요"
                else -> "좋은 저녁이에요"
            }

            WText(
                when (tab) {
                    1 -> "두뇌 깨우기"
                    2 -> "나의 기상 리포트"
                    3 -> "나에게 맞는 깨움"
                    else -> dateText
                },
                12, color = Color(0xFF77847E), weight = FontWeight.SemiBold
            )
            WText(
                when (tab) {
                    1 -> "문제 연습"
                    2 -> "기록"
                    3 -> "설정"
                    else -> greeting
                },
                24, weight = FontWeight.ExtraBold,
                letterSpacing = (-1).sp, modifier = Modifier.padding(top = 4.dp)
            )
        }
        Box {
            RoundIconButton(IconName.Bell, onBell)
            if (hasNotice) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 10.dp, end = 10.dp)
                        .size(9.dp)
                        .background(Color.White, CircleShape)
                        .padding(1.5.dp)
                        .background(Color(0xFFF06A5D), CircleShape)
                )
            }
        }
    }
}

/** 알람 설정 시트의 윗줄: 닫기, 제목, 켜기/끄기 */
@Composable
private fun DetailHeader(alarm: AlarmItem, onClose: () -> Unit, onToggle: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RoundIconButton(IconName.ArrowLeft, onClose)
        Column(
            Modifier
                .weight(1f)
                .padding(start = 12.dp)
        ) {
            WText("변경사항 자동 저장", 12, color = Color(0xFF77847E), weight = FontWeight.SemiBold)
            WText(
                "알람 설정", 20, weight = FontWeight.ExtraBold,
                letterSpacing = (-0.8).sp, modifier = Modifier.padding(top = 4.dp)
            )
        }
        WakeToggle(active = alarm.enabled, onToggle = onToggle)
    }
}

@Composable
private fun RoundIconButton(icon: IconName, onClick: () -> Unit) {
    Box(
        Modifier
            .bouncyClickable(shape = CircleShape, onClick = onClick)
            .size(44.dp)
            .shadow(2.dp, CircleShape)
            .background(Color.White, CircleShape)
            .clip(CircleShape),
        contentAlignment = Alignment.Center
    ) {
        WIcon(icon, 20.dp, Color(0xFF506159))
    }
}

/**
 * 카메라 버튼 크기 설정. 아래 3개만 바꾸면 위치, 아이콘 크기, 목록 아래 흐림 길이가 같이 맞춰진다.
 */
// 1. 카메라 버튼 전체 지름 (테두리 포함)
private val CameraButtonSize = 64.dp
// 2. 버튼을 둘러싼 노란 테두리 두께
private val CameraBorderWidth = 6.dp
// 3. 버튼 윗끝이 흰 메뉴 바 윗면보다 위로 올라오는 높이 (테두리 포함)
private val CameraProtrusion = 26.dp

/** 목록 아래끝이 배경색으로 흐려지는 구간의 높이. 흰 메뉴 바 바로 위에서 시작하고, 버튼이 튀어나온 높이의 2배라서 버튼 테두리 둘레가 자연스럽게 이어진다. */
private val BottomFadeHeight = CameraProtrusion * 2f

/** 목록 맨 아래 여백. 끝까지 내리면 마지막 내용이 흐려지는 구간 위에 온전히 보인다. */
private val ListBottomPadding = BottomFadeHeight + 12.dp

/** 흰 메뉴 바 높이 */
private val NavBarHeight = 72.dp

/** 아이콘은 테두리 안쪽 지름의 절반 크기 (버튼이나 테두리를 바꾸면 같이 변한다) */
private val CameraIconSize = (CameraButtonSize - CameraBorderWidth * 2) / 2

/** 버튼 아래끝이 흰 메뉴 바 아래에서 떨어진 거리 (위 값들로 계산) */
private val CameraButtonBottomOffset = NavBarHeight + CameraProtrusion - CameraButtonSize

@Composable
private fun BottomNav(tab: Int, onTab: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Column(
            Modifier
                .fillMaxWidth()
                .height(NavBarHeight)
                .background(Color.White)
        ) {
            HorizontalDivider(color = Color(0xFFE5ECE8))
            Row(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceAround
            ) {
                NavItem(IconName.Home, "알람", tab == 0) { onTab(0) }
                NavItem(IconName.Book, "문제", tab == 1) { onTab(1) }
                Spacer(Modifier.width(CameraButtonSize)) // 카메라 버튼 자리
                NavItem(IconName.Chart, "기록", tab == 2) { onTab(2) }
                NavItem(IconName.Settings, "설정", tab == 3) { onTab(3) }
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .windowInsetsBottomHeight(WindowInsets.navigationBars)
                .background(Color.White)
        )
    }
}

@Composable
private fun CameraButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .bouncyClickable(shape = CircleShape, onClick = onClick)
            .size(CameraButtonSize)
            .shadow(
                elevation = 8.dp,
                shape = CircleShape,
                // 기본(검정 100%)보다 연하게. 더 연하게/진하게 하려면 alpha 만 바꾸면 된다
                ambientColor = Color.Black.copy(alpha = 0.4f),
                spotColor = Color.Black.copy(alpha = 0.4f)
            )
            .background(WakeColors.Green, CircleShape)
            .border(CameraBorderWidth, WakeColors.Ivory, CircleShape)
            .clip(CircleShape),
        contentAlignment = Alignment.Center
    ) {
        WIcon(IconName.Camera, CameraIconSize, Color.White)
    }
}

@Composable
private fun NavItem(icon: IconName, label: String, active: Boolean, onClick: () -> Unit) {
    val color = if (active) WakeColors.Green else Color(0xFF9AA6A0)
    Column(
        Modifier
            .bouncyClickable(fillEffect = false, onClick = onClick) // 커지고 초록이 되는 표시가 이미 있어서 회색 효과는 뺀다
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(Modifier.boing(active, peak = 1.25f)) { WIcon(icon, 20.dp, color) }
        WText(label, 10, color = color, weight = FontWeight.Bold)
    }
}
