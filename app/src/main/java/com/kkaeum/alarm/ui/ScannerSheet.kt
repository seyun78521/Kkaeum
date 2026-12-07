package com.kkaeum.alarm.ui

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.kkaeum.alarm.ocr.QuestionImporter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun ScannerSheet(state: AppState, onDismiss: () -> Unit, onOpenProblems: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // OCR + 파서 + DB 저장을 한 번에 해 주는 도구. 시트가 닫히면 정리한다.
    val importer = remember { QuestionImporter(context.applicationContext) }
    DisposableEffect(Unit) { onDispose { importer.close() } }

    var running by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<QuestionImporter.Result?>(null) }
    // 카메라 앱이 떠 있는 동안 우리 앱이 회전/메모리 정리로 다시 만들어져도 사진 위치를 잃지 않도록 저장한다
    var cameraUri by rememberSaveable { mutableStateOf<Uri?>(null) }

    // 찍은 임시 사진 정리 (캐시 폴더 camera/ 안의 파일은 이 화면에서만 쓴다)
    fun deleteCameraFiles() {
        File(context.cacheDir, "camera").listFiles()?.forEach { it.delete() }
    }

    fun runImport(uris: List<Uri>, deleteAfter: Boolean = false) {
        if (uris.isEmpty() || running) return
        running = true
        result = null
        progress = "문제 등록 중..."

        scope.launch {
            try {
                val imported = importer.importFromUris(uris) { done, total ->
                    progress = "문제 등록 중... $done / $total"
                }
                result = imported
                state.reloadQuestions()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                result = QuestionImporter.Result(0, listOf(e.message ?: e.javaClass.simpleName))
            } finally {
                running = false
                if (deleteAfter) deleteCameraFiles()
            }
        }
    }

    val pickImages = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris -> runImport(uris) }

    val takePicture = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = cameraUri
        cameraUri = null
        if (success && uri != null) runImport(listOf(uri), deleteAfter = true)
        else deleteCameraFiles() // 촬영 취소: 만들어 둔 빈 파일 정리
    }

    fun launchCamera() {
        try {
            // 찍은 사진은 캐시 폴더의 임시 파일에 저장된다 (file_paths.xml 의 camera 폴더)
            val dir = File(context.cacheDir, "camera").apply { mkdirs() }
            val file = File.createTempFile("capture_", ".jpg", dir)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            cameraUri = uri
            takePicture.launch(uri)
        } catch (e: ActivityNotFoundException) {
            // 카메라 앱이 없거나 비활성화된 기기
            deleteCameraFiles()
            result = QuestionImporter.Result(0, listOf("카메라 앱을 열 수 없어요. '앨범에서 선택'을 이용해 주세요."))
        } catch (e: Exception) {
            deleteCameraFiles()
            result = QuestionImporter.Result(0, listOf("카메라를 시작하지 못했어요: ${e.message ?: e.javaClass.simpleName}"))
        }
    }

    WakeSheet("CAMERA", "카메라로 문제 등록", onDismiss) {
        WText(
            "영어 듣기(Part 2) 문제집 페이지를 찍으면 문제와 보기(A/B/C)를 나눠서 저장해요. " +
                    "해설이 함께 찍혀 있으면 정답도 자동으로 채워져요.", 12,
            color = WakeColors.Subtle, lineHeight = 20.sp
        )

        Row(
            Modifier
                .padding(top = 16.dp)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            BigButton("사진 찍기", { launchCamera() }, Modifier.weight(1f), enabled = !running)
            BigButton(
                "앨범에서 선택", { pickImages.launch(arrayOf("image/*")) },
                Modifier.weight(1f), enabled = !running, color = WakeColors.Deep
            )
        }

        if (running) {
            Row(
                Modifier
                    .padding(top = 20.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(WakeColors.MintSoft)
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    color = WakeColors.Green,
                    strokeWidth = 3.dp
                )
                WText(progress, 13, weight = FontWeight.SemiBold, modifier = Modifier.padding(start = 12.dp))
            }
        }

        result?.let { done ->
            Column(
                Modifier
                    .padding(top = 20.dp)
                    .popIn()
                    .fillMaxWidth()
                    .wakeCard(radius = 18.dp, border = WakeColors.Border)
                    .padding(16.dp)
            ) {
                WText("등록 결과", 14, weight = FontWeight.ExtraBold)
                WText(
                    "새로 저장된 문제 ${done.saved}개", 13, color = WakeColors.GreenDark,
                    weight = FontWeight.Bold,
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .boing(done.saved > 0, peak = 1.12f, skipInitial = false)
                )
                if (done.rawLineCount > 0) {
                    WText(
                        "OCR 글자 인식 결과: ${done.rawLineCount}줄 텍스트 감지 완료", 11,
                        color = WakeColors.Green, weight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                WText(
                    "읽지 못한 사진 ${done.failed.size}장 · 문제로 만들지 못한 것 ${done.skipped.size}개", 11,
                    color = WakeColors.Subtle, modifier = Modifier.padding(top = 4.dp)
                )
                if (done.saved == 0) {
                    WText(
                        "팁: 글자가 어둡거나 흐릿하게 촬영되면 인식이 어려울 수 있습니다. 문제 번호(예: 1.)와 글자가 잘 보이도록 수평으로 밝게 촬영해 주세요.", 11,
                        color = WakeColors.Subtle, lineHeight = 18.sp,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
                (done.failed + done.skipped).take(5).forEach { reason ->
                    WText(
                        "· $reason", 10, color = WakeColors.RedDark,
                        lineHeight = 16.sp, modifier = Modifier.padding(top = 4.dp)
                    )
                }
                if (done.saved > 0) {
                    BigButton(
                        "저장된 문제 보기", { onOpenProblems() },
                        Modifier.padding(top = 14.dp)
                    )
                }
            }
        }
    }
}
