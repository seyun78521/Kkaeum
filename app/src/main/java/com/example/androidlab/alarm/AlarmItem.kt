package com.example.androidlab.alarm

import java.util.Calendar

// 알람 하나를 나타내는 클래스. (시각, 사용 여부, 반복 요일)
// data class = 값을 담는 상자 전용 클래스. Java로 치면 getter, equals, toString을 자동으로 만들어 주는 클래스다.
// var = 나중에 바꿀 수 있는 값 / val = 한 번 정하면 못 바꾸는 값 (Java의 final)
// days에는 Calendar.MONDAY 같은 요일 상수가 들어간다. 기본값은 매일.
data class AlarmItem(
    val id: Int,
    var hour: Int,
    var minute: Int,
    var enabled: Boolean = true,
    val days: MutableSet<Int> = mutableSetOf(
        Calendar.MONDAY,
        Calendar.TUESDAY,
        Calendar.WEDNESDAY,
        Calendar.THURSDAY,
        Calendar.FRIDAY,
        Calendar.SATURDAY,
        Calendar.SUNDAY
    )
)
