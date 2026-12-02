package com.example.androidlab.pager

import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.FileProvider
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import com.example.androidlab.R
import com.example.androidlab.data.AppDatabase
import com.example.androidlab.data.Question
import com.example.androidlab.data.QuestionSync
import com.example.androidlab.ocr.QuestionImporter
import com.example.androidlab.tts.QuestionReader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

/*
 * 문제 등록 · 정답 입력 · 문제 풀기 · 서버 공유 화면 (예전 MainActivity 를 Fragment 로 옮긴 것).
 * 흐름: 사진 등록(OCR → 저장) → 정답 입력 → 문제 풀기(읽기 → 5초 대기 → 정오답 표시)
 *
 * 예전과 달라진 점
 *  - 화면이 눈앞에서 사라지면(onPause) 읽던 소리와 5초 기다림을 멈춘다.
 *  - TTS(읽기)와 OCR 도구는 처음 쓸 때 만든다. 화면을 돌려 볼 때마다 새로 만들지 않으려는 것이다.
 *  - 정답 입력 중인 문제, 푼 문제는 QuizViewModel 에 넣어서 해설 화면이 볼 수 있게 한다.
 *  - lifecycleScope 대신 viewLifecycleOwner.lifecycleScope 를 쓴다. (Fragment 의 "화면"이 살아 있는 동안만 도는 작업)
 */
class QuizFragment : Fragment(R.layout.fragment_quiz) {

    private val vm: QuizViewModel by activityViewModels()

    private var importer: QuestionImporter? = null // 사진 → 문제 저장 (처음 쓸 때 만든다)
    private var reader: QuestionReader? = null     // 문제 → 소리 (처음 쓸 때 만든다)
    private lateinit var statusText: TextView      // 결과를 보여주는 글자칸

    // 지금 화면이 "문제 풀기" 중인지 알려 주는 모드 값.
    // false = 정답 입력 모드 (A/B/C 를 누르면 정답으로 저장)
    // true  = 문제 풀기 모드 (A/B/C 를 누르면 "내 답"으로 선택만 한다)
    private var isSolving = false

    // 정답 입력 모드에서 지금 보여 주고 있는 문제. 없으면 null.
    private var currentQuestion: Question? = null

    // 문제 풀기 모드에서 지금 푸는 문제와, 사용자가 마지막으로 고른 답("A"/"B"/"C", 안 골랐으면 "")
    private var solvingQuestion: Question? = null
    private var selectedAnswer = ""

    // 답이 확정됐는가? true 가 되면 A/B/C 를 눌러도 답이 바뀌지 않는다.
    private var isConfirmed = false

    // 지금 돌고 있는 "문제 풀기" 작업. 다른 버튼을 누르면 이 작업을 취소해서 읽기를 멈춘다.
    private var solveJob: Job? = null

    // 사진 여러 장을 고르는 선택 창
    private val pickImages =
        registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
            if (uris.isNotEmpty()) importQuestions(uris)
        }

    // 카메라로 찍은 사진이 저장될 주소
    private var cameraUri: Uri? = null

    // 카메라 앱을 띄우고, 촬영이 끝나면 { } 안이 실행된다. success = 사진을 실제로 찍었는가
    private val takePicture =
        registerForActivityResult(ActivityResultContracts.TakePicture()) { success: Boolean ->
            val uri = cameraUri
            if (success && uri != null) importQuestions(listOf(uri))
        }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        statusText = view.findViewById(R.id.statusText)

        view.findViewById<Button>(R.id.importButton).setOnClickListener {
            stopSolving()
            showImportSourceDialog() // 카메라 / 사진첩 선택 창
        }
        view.findViewById<Button>(R.id.answerStartButton).setOnClickListener { showNextWithoutAnswer() }
        view.findViewById<Button>(R.id.solveButton).setOnClickListener { startSolving() }

        // A/B/C 버튼은 모드에 따라 하는 일이 다르다. 그 구분은 onChoiceClick 에서 한다.
        view.findViewById<Button>(R.id.answerAButton).setOnClickListener { onChoiceClick("A") }
        view.findViewById<Button>(R.id.answerBButton).setOnClickListener { onChoiceClick("B") }
        view.findViewById<Button>(R.id.answerCButton).setOnClickListener { onChoiceClick("C") }

        // 서버와 주고받는 버튼 (사용자가 직접 누를 때만 통신한다)
        view.findViewById<Button>(R.id.uploadButton).setOnClickListener { uploadQuestions() }
        view.findViewById<Button>(R.id.downloadButton).setOnClickListener { downloadQuestions() }
    }

    // 울림 화면에서 정답을 맞히고 넘어왔다면, 그 결과 글을 한 번 보여 준다
    override fun onResume() {
        super.onResume()
        val message = vm.quizStatus
        if (message != null) {
            statusText.text = message
            vm.quizStatus = null
        }
    }

    // 다른 화면으로 넘어가면 읽던 소리와 기다림을 멈춘다
    override fun onPause() {
        if (solveJob?.isActive == true) {
            stopSolving()
            statusText.text = "문제 풀기가 중단되었습니다."
        }
        super.onPause()
    }

    override fun onDestroyView() {
        stopSolving()
        reader?.shutdown()
        reader = null
        importer?.close()
        importer = null
        super.onDestroyView()
    }

    // ===== 도구 만들기 (처음 쓸 때 한 번만) =====

    private fun getReader(): QuestionReader =
        reader ?: QuestionReader(requireContext().applicationContext).also { reader = it }

    private fun getImporter(): QuestionImporter =
        importer ?: QuestionImporter(requireContext().applicationContext).also { importer = it }

    // ===== 사진 등록 =====

    // "카메라로 촬영 / 사진첩에서 선택" 중 고르는 창을 띄운다
    private fun showImportSourceDialog() {
        val items = arrayOf("카메라로 촬영", "사진첩에서 선택")
        AlertDialog.Builder(requireContext())
            .setTitle("문제 사진 등록")
            .setItems(items) { _, which -> // which = 누른 항목의 번호 (0, 1)
                if (which == 0) {
                    launchCamera()
                } else {
                    pickImages.launch(arrayOf("image/*"))
                }
            }
            .show()
    }

    // 카메라 앱을 띄운다. 찍은 사진은 캐시 폴더의 임시 파일에 저장된다.
    private fun launchCamera() {
        val context = requireContext()
        val dir = File(context.cacheDir, "camera").apply { mkdirs() }   // file_paths.xml의 path와 같아야 한다
        val file = File.createTempFile("capture_", ".jpg", dir)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        cameraUri = uri
        takePicture.launch(uri)
    }

    // 사진 → OCR → DB 저장
    private fun importQuestions(uris: List<Uri>) {
        if (view == null) return // 화면이 없으면(드문 경우) 아무것도 하지 않는다

        viewLifecycleOwner.lifecycleScope.launch {
            statusText.text = "문제 등록 중..."

            // 처리하는 동안 진행 상황({ done, total } 부분)을 화면에 보여준다
            val result = getImporter().importFromUris(uris) { done, total ->
                statusText.text = "문제 등록 중... $done / $total"
            }

            statusText.text = buildString {
                append("등록 완료\n")
                append("저장된 문제: ${result.saved}개\n")
                append("이미지 실패: ${result.failed.size}장\n")
                append("문제 인식 실패: ${result.skipped.size}개")
                if (result.failed.isNotEmpty()) {
                    append("\n\n[이미지 실패]\n${result.failed.joinToString("\n")}")
                }
                if (result.skipped.isNotEmpty()) {
                    append("\n\n[문제 인식 실패]\n${result.skipped.joinToString("\n")}")
                }
            }
        }
    }

    // ===== A/B/C 버튼을 눌렀을 때 =====
    private fun onChoiceClick(letter: String) {
        if (isSolving) {
            selectAnswer(letter) // 문제 풀기 중: 내 답으로 선택
        } else {
            saveAnswer(letter)   // 정답 입력 중: 정답으로 저장
        }
    }

    // ===== 정답 입력 모드 =====

    // 정답이 비어 있는 문제를 하나 꺼내 화면에 보여준다
    private fun showNextWithoutAnswer() {
        stopSolving()
        isSolving = false
        viewLifecycleOwner.lifecycleScope.launch {
            val dao = AppDatabase.getInstance(requireContext().applicationContext).questionDao()
            val question = dao.getNextWithoutAnswer()
            currentQuestion = question

            if (question == null) {
                statusText.text = "정답을 입력할 문제가 없습니다. (모두 입력했거나 문제가 없음)"
            } else {
                // 정답을 찾는 데 해설이 도움이 되므로, 해설 화면에도 이 문제를 보여 준다
                vm.explainQuestion = question
                statusText.text = "정답을 눌러 주세요 (책을 보고 A / B / C)\n" +
                        "(옆으로 밀면 이 문제의 해설을 볼 수 있습니다)\n\n" +
                        question.toDisplayText()
            }
        }
    }

    // 지금 보여준 문제의 정답을 저장하고, 다음 문제를 보여준다
    private fun saveAnswer(answer: String) {
        val question = currentQuestion ?: return

        viewLifecycleOwner.lifecycleScope.launch {
            val dao = AppDatabase.getInstance(requireContext().applicationContext).questionDao()
            dao.setAnswer(question.id, answer)
            showNextWithoutAnswer()
        }
    }

    // ===== 문제 풀기 모드 =====

    // 정답이 입력된 문제를 랜덤으로 1개 꺼내 보여 주고, 소리로 읽는다.
    // 다 읽은 뒤 5초를 기다렸다가, 답을 확정하고 정답/오답을 표시한다.
    private fun startSolving() {
        stopSolving()
        isSolving = true

        val appContext = requireContext().applicationContext

        solveJob = viewLifecycleOwner.lifecycleScope.launch {
            val dao = AppDatabase.getInstance(appContext).questionDao()
            val question = dao.getRandomWithAnswer()

            solvingQuestion = question
            selectedAnswer = ""
            isConfirmed = false

            if (question == null) {
                statusText.text = "정답이 입력된 문제가 없습니다. 먼저 정답을 입력하세요"
                return@launch
            }

            showSolveScreen("읽는 중... (A / B / C 를 골라도 됩니다)")

            // 소리로 읽는다. 다 읽을 때까지 여기서 기다린다. (실패하면 false)
            val readOk = getReader().read(question)

            showSolveScreen("읽기 끝! 5초 안에 답을 골라 주세요")
            delay(5000)

            // 마지막에 고른 답으로 확정하고 결과를 보여 준다
            isConfirmed = true
            showResult(question, readOk)
        }
    }

    // 읽던 작업을 멈춘다
    private fun stopSolving() {
        solveJob?.cancel()
        solveJob = null

        isSolving = false
        solvingQuestion = null
        currentQuestion = null
        selectedAnswer = ""
        isConfirmed = false
    }

    // 문제 풀기 중에 A/B/C 를 누르면 "내 답"으로 기록하고 화면을 다시 그린다.
    private fun selectAnswer(letter: String) {
        if (solvingQuestion == null || isConfirmed) return

        selectedAnswer = letter
        showSolveScreen("답을 골라 주세요 (마지막에 고른 답으로 확정됩니다)")
    }

    // 문제 풀기 화면을 글자로 그린다. 문제 + 안내 글 + 지금 고른 답
    private fun showSolveScreen(guide: String) {
        val question = solvingQuestion ?: return

        val selected = selectedAnswer.ifEmpty { "(아직 안 골랐음)" }
        statusText.text = guide + "\n\n" + question.toDisplayText() + "\n\n선택한 답: $selected"
    }

    // 확정 후, 마지막에 고른 답과 정답을 비교해서 결과를 보여 준다
    private fun showResult(question: Question, readOk: Boolean) {
        val readNote = if (readOk) "" else "(읽기에 실패했습니다. 소리 설정을 확인해 주세요)\n\n"

        val result = when {
            selectedAnswer.isEmpty() -> "답을 고르지 않았습니다. 정답: ${question.correctAnswer}"
            selectedAnswer == question.correctAnswer -> "정답입니다! (내 답: $selectedAnswer)"
            else -> "오답입니다. (내 답: $selectedAnswer / 정답: ${question.correctAnswer})"
        }

        // 푼 문제를 해설 화면에 넘긴다
        vm.explainQuestion = question

        statusText.text = readNote + question.toDisplayText() + "\n\n" + result +
                "\n\n(옆으로 밀면 해설을 볼 수 있습니다)"
    }

    // ===== 서버 동기화 =====

    // Room의 정답이 입력된 문제만 서버에 올린다
    private fun uploadQuestions() {
        stopSolving()
        val appContext = requireContext().applicationContext
        viewLifecycleOwner.lifecycleScope.launch {
            statusText.text = "업로드 중..."
            try {
                val dao = AppDatabase.getInstance(appContext).questionDao()
                val count = QuestionSync.upload(dao)
                statusText.text = "업로드 완료\n정답이 입력된 문제 ${count}개를 올렸습니다."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                statusText.text = "업로드 실패\n${e.message}"
            }
        }
    }

    // 서버의 문제 중 내 폰에 없는 것만 받아서 Room에 저장한다
    private fun downloadQuestions() {
        stopSolving()
        val appContext = requireContext().applicationContext
        viewLifecycleOwner.lifecycleScope.launch {
            statusText.text = "받는 중..."
            try {
                val dao = AppDatabase.getInstance(appContext).questionDao()
                val added = QuestionSync.download(dao)
                statusText.text = "받기 완료\n새로 저장된 문제: ${added}개\n(이미 있는 문제는 건너뜀)"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                statusText.text = "서버 연결 실패\n저장된 문제로는 계속 풀 수 있습니다."
            }
        }
    }
}
