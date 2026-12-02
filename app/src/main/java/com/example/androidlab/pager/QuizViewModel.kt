package com.example.androidlab.pager

import androidx.lifecycle.ViewModel
import com.example.androidlab.data.Question

/*
 * 문제 화면과 해설 화면이 함께 쓰는 보관함.
 * ViewModel = 화면(Fragment)이 닫혔다 다시 만들어져도 값이 남아 있는 보관함.
 * 두 화면이 같은 보관함을 쓰므로, 문제 화면에서 본 문제를 해설 화면이 알 수 있다.
 */
class QuizViewModel : ViewModel() {

    // 해설 화면에 보여 줄 문제. 없으면 null.
    // 문제 화면에서 "정답 입력 중인 문제" 또는 "푼 문제"가 여기에 들어온다.
    var explainQuestion: Question? = null

    // 문제 화면에 한 번 보여 줄 글. (울림 화면에서 정답을 맞히고 넘어왔을 때 쓴다)
    // 문제 화면이 보여 주고 나면 null 로 비운다.
    var quizStatus: String? = null
}

// 문제를 화면에 보여줄 글로 만든다. (문제 화면과 해설 화면에서 같이 쓴다)
// fun Question.toDisplayText() = Question 에 새 함수를 붙이는 Kotlin 문법 (확장 함수)
fun Question.toDisplayText(): String =
    "$questionText\n\nA. $choiceA\nB. $choiceB\nC. $choiceC"
