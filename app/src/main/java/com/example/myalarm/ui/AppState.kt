package com.example.myalarm.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.myalarm.AlarmGroup
import com.example.myalarm.AlarmItem
import com.example.myalarm.AlarmScheduler
import com.example.myalarm.AppStore
import com.example.myalarm.ProblemRecord
import com.example.myalarm.data.AppDatabase
import com.example.myalarm.data.Question
import com.example.myalarm.data.QuestionSync
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * 화면이 들고 있는 상태. 값을 바꾸면 저장(SharedPreferences)과 알람 예약(AlarmManager)까지 한 번에 한다.
 * 이전에는 화면(MainActivity)에 들어 있던 "알람 목록 + 저장 + 예약" 동작을 여기로 모았다.
 */
class AppState(private val appContext: Context) {

    val alarms = mutableStateListOf<AlarmItem>()
    val groups = mutableStateListOf<AlarmGroup>()

    /** 사진으로 등록해 DB(Room)에 저장된 문제들 (최근 등록한 것이 위) */
    var questions by mutableStateOf<List<Question>>(emptyList())
        private set

    var records by mutableStateOf<List<ProblemRecord>>(emptyList())
        private set
    var successDays by mutableStateOf<Set<String>>(emptySet())
        private set

    /** 서버와 주고받는 중인가 (버튼이 연달아 눌리지 않게 한다) */
    var syncing by mutableStateOf(false)
        private set

    /** 서버 올리기/받기 결과 글 (아직 안 했으면 null) */
    var syncStatus by mutableStateOf<String?>(null)
        private set

    /** 1분마다 갱신되는 현재 시각(밀리초). "다음 알람까지 남은 시간" 계산에 쓴다. */
    var now by mutableLongStateOf(System.currentTimeMillis())
        private set

    /** 화면이 다시 보일 때마다 1씩 늘어난다. 권한 상태처럼 밖에서 바뀌는 값을 다시 읽게 하려는 용도. */
    var resumeTick by mutableIntStateOf(0)
        private set

    // DB 읽기/쓰기는 시간이 걸리므로 화면과 별도로 돌리는 작업 공간 (앱 화면이 닫히면 close()로 정리)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val questionDao get() = AppDatabase.getInstance(appContext).questionDao()

    init {
        reload()
    }

    fun close() {
        scope.cancel()
    }

    fun reload() {
        alarms.clear()
        alarms.addAll(AlarmScheduler.load(appContext))
        groups.clear()
        groups.addAll(AppStore.loadGroups(appContext))
        reloadQuestions()
        records = AppStore.loadRecords(appContext)
        successDays = AppStore.loadSuccessDays(appContext)
        now = System.currentTimeMillis()
        resumeTick += 1
    }

    fun tick() {
        now = System.currentTimeMillis()
    }

    // ---------- 알람 ----------

    fun nextId(): Int = (alarms.maxOfOrNull { it.id } ?: 0) + 1

    fun add(alarm: AlarmItem) {
        alarms.add(alarm)
        persistAndSchedule(alarm)
    }

    fun update(alarm: AlarmItem) {
        val index = alarms.indexOfFirst { it.id == alarm.id }
        if (index < 0) return
        alarms[index] = alarm
        persistAndSchedule(alarm)
    }

    fun toggle(id: Int) {
        val alarm = alarms.firstOrNull { it.id == id } ?: return
        update(alarm.copy(enabled = !alarm.enabled))
    }

    fun delete(id: Int) {
        val alarm = alarms.firstOrNull { it.id == id } ?: return
        AlarmScheduler.cancel(appContext, alarm)
        alarms.removeAll { it.id == id }
        AlarmScheduler.save(appContext, alarms.toList())

        // 그룹에서도 빼준다
        val cleaned = groups.map { it.copy(alarmIds = it.alarmIds.filter { a -> a != id }) }
            .filter { it.alarmIds.isNotEmpty() }
        groups.clear()
        groups.addAll(cleaned)
        AppStore.saveGroups(appContext, groups.toList())
    }

    private fun persistAndSchedule(alarm: AlarmItem) {
        AlarmScheduler.save(appContext, alarms.toList())
        AlarmScheduler.scheduleNext(appContext, alarm)
    }

    // ---------- 알람 그룹 ----------

    fun addGroup(name: String, alarmIds: List<Int>) {
        groups.add(AlarmGroup(System.currentTimeMillis(), name, alarmIds))
        AppStore.saveGroups(appContext, groups.toList())
    }

    /** 그룹에 묶인 알람을 한꺼번에 켜거나 끈다 */
    fun setGroupEnabled(group: AlarmGroup, enabled: Boolean) {
        group.alarmIds.forEach { id ->
            val alarm = alarms.firstOrNull { it.id == id } ?: return@forEach
            if (alarm.enabled != enabled) update(alarm.copy(enabled = enabled))
        }
    }

    fun isGroupEnabled(group: AlarmGroup): Boolean =
        group.alarmIds.any { id -> alarms.firstOrNull { it.id == id }?.enabled == true }

    // ---------- 사진으로 등록한 문제 (Room DB) ----------

    /** DB에서 문제 목록을 다시 읽는다 */
    fun reloadQuestions() {
        scope.launch {
            questions = questionDao.getAll().sortedByDescending { it.id }
        }
    }

    /** 문제의 정답(A/B/C)을 저장한다 */
    fun setQuestionAnswer(id: Long, answer: String) {
        scope.launch {
            questionDao.setAnswer(id, answer)
            reloadQuestions()
        }
    }

    /** 잘못 읽힌 문제를 지운다 */
    fun deleteQuestion(id: Long) {
        scope.launch {
            questionDao.delete(id)
            reloadQuestions()
        }
    }

    // ---------- 문제 공유 (Firebase 서버) ----------

    /** 정답이 입력된 내 문제를 서버에 올린다 */
    fun uploadQuestions() {
        if (syncing) return
        syncing = true
        syncStatus = "업로드 중..."
        scope.launch {
            try {
                val count = QuestionSync.upload(questionDao)
                syncStatus = "업로드 완료\n정답이 입력된 문제 ${count}개를 올렸어요."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                syncStatus = "업로드 실패\n${e.message ?: "서버에 연결하지 못했어요."}"
            } finally {
                syncing = false
            }
        }
    }

    /** 서버의 문제 중 내 폰에 없는 것만 받아서 DB에 저장한다 */
    fun downloadQuestions() {
        if (syncing) return
        syncing = true
        syncStatus = "받는 중..."
        scope.launch {
            try {
                val added = QuestionSync.download(questionDao)
                syncStatus = "받기 완료\n새로 저장된 문제: ${added}개 (이미 있는 문제는 건너뛰었어요)"
                reloadQuestions()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                syncStatus = "서버 연결 실패\n저장된 문제로는 계속 풀 수 있어요."
            } finally {
                syncing = false
            }
        }
    }

    /** 정답이 아직 입력되지 않은 문제 수 */
    fun unansweredCount(): Int = questions.count { it.correctAnswer.isEmpty() }

    /** 연습 중 틀렸던 계산 문제들 (중복 제거, 최근 순) */
    fun wrongProblems(): List<String> =
        records.filter { it.wrong }.sortedByDescending { it.timestamp }.map { it.problem }.distinct()
}
