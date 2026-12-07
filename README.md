# 깨움

영어 듣기 문제를 맞혀야 꺼지는 알람 앱입니다.
알람이 울리면 문제와 보기를 소리로만 읽어 주고, 정해진 개수를 모두 맞혀야 알람이 꺼집니다.

## 주요 기능

**알람**
- 요일 반복, 알람별 볼륨, 난이도(쉬움 2문제 / 보통 3문제 / 어려움 5문제)
- 평일·주말처럼 여러 알람을 그룹으로 묶어 한 번에 켜고 끄기
- 잠금 화면 위에서도 울리고, 재부팅 후에도 예약 유지

**알람 해제**
- 밀어서 시작 → 카운트다운 → TTS로 문제와 보기 읽기 → 5초 안에 고르기
- 틀려도 정답은 알려 주지 않고 다른 문제를 냅니다
- 소리로 읽지 못하면 문제 문장을 화면에 보여 줍니다

**문제 등록**
- 사진을 찍으면 ML Kit OCR로 글자를 인식해 문제·보기(A/B/C)·정답·해설로 나눠 저장
- 다른 사용자가 공유한 문제를 내 문제로 저장하거나, 내 문제를 공유

**기록**
- 한 번에 알람을 끈 날을 달력으로 표시하고 연속 성공일 계산
- 최근 30일 오답률, 틀린 문제 다시 풀기
- 저장한 문제로 듣기 연습

## 기술 스택

| 구분 | 사용 |
|---|---|
| 앱 | Kotlin, Jetpack Compose (Material 3) |
| 저장 | Room (문제), SharedPreferences (알람·기록) |
| 문자 인식 | ML Kit Text Recognition (한국어·라틴) |
| 공유 문제 | Firebase Firestore REST API + 익명 로그인 |
| 관리 서버 | Next.js + Payload CMS (`server/`) |

최소 Android 8.0 (API 26)

## 프로젝트 구조

```
app/src/main/java/com/kkaeum/alarm/
├── AlarmScheduler.kt        알람 저장·예약
├── AlarmRing.kt             알람이 울린 뒤 알림·화면 흐름
├── AlarmSoundService.kt     알람 소리·진동
├── SharedProblemsRepository.kt  Firestore 공유 문제
├── data/                    Room DB
├── ocr/                     사진 → 문제 변환
└── ui/                      Compose 화면
server/                      관리용 웹 서버
```

## 실행

Android Studio에서 프로젝트를 열고 `app`을 실행합니다.

알람이 제대로 울리려면 앱의 **설정 → 알람 권한 점검**에서 정확한 알람, 알림, 전체 화면 알림 권한을 허용해야 합니다.
