package com.example.androidlab.alarm

/*
 * 지금 앱 화면이 사용자 눈앞에 열려 있는지 알려 주는 표시.
 * MainPagerActivity 가 보이기 시작하면(onStart) true, 안 보이게 되면(onStop) false 로 바꾼다.
 * AlarmReceiver 가 이 값을 보고, 앱이 열려 있으면 알림 팝업 없이 울림 화면을 바로 띄운다.
 *
 * object = 객체가 딱 하나만 있는 클래스. @Volatile = 여러 곳에서 읽고 써도 항상 최신 값을 본다.
 */
object AppVisibility {
    @Volatile
    var isForeground = false
}
