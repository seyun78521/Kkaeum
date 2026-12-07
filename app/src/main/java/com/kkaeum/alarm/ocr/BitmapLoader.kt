package com.kkaeum.alarm.ocr

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayInputStream
import java.io.InputStream

// 사진 파일을 Bitmap(사진 데이터)으로 읽고, 똑바로 세워서 돌려주는 도구.
// 폰으로 찍은 사진은 "옆으로 누운 채" 저장되고 회전 정보(EXIF)만 따로 적혀 있는 경우가 많다.
// 이 정보를 무시하면 OCR이 글자 위치를 잘못 읽으므로, 여기서 먼저 돌려 놓는다.
object BitmapLoader {

    // OCR 에 넘기는 사진의 긴 변 최대 픽셀 수
    private const val MAX_SIDE = 4096

    fun decodeUpright(input: InputStream): Bitmap {
        // 1) 파일 내용을 전부 바이트 배열로 읽는다. (같은 내용을 두 번 쓰려고 한 번에 읽어 둔다)
        val bytes = input.readBytes()

        // 2) 먼저 크기만 확인한다. (픽셀은 읽지 않아서 메모리를 거의 안 쓴다)
        //    5000만 화소 사진을 그대로 읽으면 Bitmap 하나가 200MB 라서 앱이 메모리 부족(OOM)으로 꺼질 수 있다.
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw IllegalArgumentException("이미지를 읽을 수 없습니다.")
        }
        // 긴 변이 MAX_SIDE 이하가 될 때까지 가로세로를 반으로 줄여서 읽는다. (일반 1200만 화소 사진은 그대로)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > MAX_SIDE) sample *= 2

        // 3) 바이트를 Bitmap으로 바꾼다. 읽을 수 없는 파일이면 null이 나와서 예외를 던진다.
        val bitmap = BitmapFactory.decodeByteArray(
            bytes, 0, bytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample }
        ) ?: throw IllegalArgumentException("이미지를 읽을 수 없습니다.")

        // 3) 사진에 적힌 회전 정보를 읽는다. 없으면 "정상 방향"으로 본다.
        val orientation = ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL
        )

        // 4) 회전 정보에 맞는 변환(Matrix)을 만든다. Matrix = 돌리기/뒤집기 규칙
        // postRotate(90f) = 90도 돌리기, postScale(-1f, 1f) = 좌우 뒤집기. (f는 소수(float)라는 표시)
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f) // 좌우 뒤집기
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)   // 상하 뒤집기
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return bitmap // 이미 똑바른 사진이면 그대로 돌려준다
        }

        // 5) 변환을 적용한 새 Bitmap을 만들고, 원래 것은 메모리에서 비운다 (메모리 관리)
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated != bitmap) bitmap.recycle()
        return rotated
    }
}