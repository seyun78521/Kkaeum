# 깨움 (MyAlarm) — 알람 + 문제풀이 통합 앱

두 프로젝트를 하나로 합친 안드로이드 앱입니다. (Kotlin + Jetpack Compose)

## 어디서 가져왔나
| 부분 | 기준 |
|---|---|
| 화면(UI), 알람 설정·예약, 알람 울림 알림/연결 (`ui/`, `AlarmScheduler`, `AlarmReceiver`, `BootReceiver`, `MainActivity`) | KKaeum_Alarm_Application_Development (2번) |
| 알람 울린 뒤 문제 출제 (TTS로 읽기 → 5초 안에 A/B/C → 오답이면 계속 울림), 알람음 일시정지/재개 (`AlarmRingActivity`, `AlarmSoundService`, `tts/`) | alram-alarm-merge (1번) |
| 문제 공유 (Firebase 익명 로그인 + Firestore 올리기/받기) (`data/QuestionSync`, `data/QuestionKey`) | alram-alarm-merge (1번) |
| 사진 → OCR → 문제 등록 (`ocr/`, `data/`) | 2번 (삭제 기능 포함) |

## 알람이 울린 뒤 흐름
1. 알람이 울리면 문제 화면이 뜬다 (잠금 화면 위, 뒤로가기 불가).
2. 오른쪽 끝까지 밀면 시작 → 알람음이 잠깐 멈추고 문제와 보기를 소리로 읽는다.
3. 다 읽은 뒤 5초 안에 A/B/C를 고른다. 마지막에 고른 답으로 확정된다.
4. 정답: 알람 설정의 난이도만큼 맞히면 알람이 꺼진다 (쉬움 2 / 보통 3 / 어려움 5). 오답: 알람이 다시 울리고 다음 문제.
5. 정답이 입력된 문제가 없으면 문제 없이 알람을 끌 수 있다.

## 처음 실행할 때
1. Android Studio 로 이 폴더를 열고 Gradle Sync.
2. 실행 후 알림 권한 허용, 설정 > 알람 권한 점검에서 세 항목이 "허용됨"인지 확인.
3. 문제 공유는 인터넷이 필요하다.

## 참고
- `applicationId` 는 `com.example.androidlab` 이다. `app/google-services.json` (Firebase) 이 이 이름으로 등록되어 있기 때문이다.
  코드 패키지(`namespace`)는 `com.example.myalarm` 그대로다.
- 서버 폴더(`server/`, Next.js + Payload)와 REST 방식 공유(`SharedProblemsRepository`)는 Firestore 공유로 대체되어 뺐다.
