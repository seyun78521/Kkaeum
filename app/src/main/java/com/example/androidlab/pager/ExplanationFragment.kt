package com.example.androidlab.pager

import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import com.example.androidlab.R
import com.example.androidlab.data.AppDatabase
import com.example.androidlab.data.Question
import kotlinx.coroutines.launch

/*
 * 해설 화면.
 * 문제 화면에서 보던 문제(정답 입력 중인 문제, 또는 방금 푼 문제)의 정답과 해설을 보여 준다.
 * "다른 문제 해설 보기" 버튼을 누르면 해설이 있는 문제 중 하나를 랜덤으로 보여 준다.
 *
 * 이 파일에 나오는 Kotlin 표기
 *  - by activityViewModels() = 앱 화면(Activity) 하나에 붙은 보관함을 가져온다. 다른 Fragment와 같은 보관함이다.
 */
class ExplanationFragment : Fragment(R.layout.fragment_explanation) {

    private val vm: QuizViewModel by activityViewModels()

    private lateinit var explanationText: TextView

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        explanationText = view.findViewById(R.id.explanationText)

        view.findViewById<Button>(R.id.randomExplanationButton)
            .setOnClickListener { showRandom() }
    }

    // 이 화면이 사용자 눈앞에 왔을 때마다 최신 문제로 다시 그린다.
    // (ViewPager2는 지금 보이는 화면만 resume 상태로 둔다)
    override fun onResume() {
        super.onResume()
        render()
    }

    // 보관함의 문제를 글자로 그린다
    private fun render() {
        val q = vm.explainQuestion
        explanationText.text = if (q == null) {
            "아직 보여 줄 문제가 없습니다.\n\n" +
                    "문제 화면에서 문제를 풀거나 정답을 입력하면 여기에 해설이 나옵니다.\n" +
                    "또는 아래 버튼으로 다른 문제의 해설을 볼 수 있습니다."
        } else {
            buildText(q)
        }
    }

    // 문제 + 정답 + 해설 글을 만든다
    private fun buildText(q: Question): String {
        val answer = q.correctAnswer.ifEmpty { "(아직 입력 안 됨)" }
        val explanation = q.explanation.ifEmpty { "(이 문제는 해설이 없습니다)" }
        return q.toDisplayText() + "\n\n정답: $answer\n\n해설: $explanation"
    }

    // 해설이 있는 문제를 랜덤으로 하나 꺼내 보여 준다
    private fun showRandom() {
        val dao = AppDatabase.getInstance(requireContext().applicationContext).questionDao()

        viewLifecycleOwner.lifecycleScope.launch {
            val q = dao.getRandomWithExplanation()
            if (q == null) {
                explanationText.text = "해설이 저장된 문제가 없습니다."
                return@launch
            }
            vm.explainQuestion = q
            render()
        }
    }
}
