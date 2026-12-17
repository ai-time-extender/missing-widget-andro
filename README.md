# 실종자 위젯 (가칭)

내 근처 실종자를 **알림 없이** 홈 위젯과 잠금화면에 조용히 띄워 두는 안드로이드 앱입니다.
자료는 경찰청 안전Dream 실종경보 정보이며, 비상업적으로 운영합니다.

- 설계서: "실종자 위젯 앱 개발 설계서" (프로젝트 문서)
- UI 시안: "실종자 위젯 앱 UI 시안" (프로젝트 아티팩트)

> 지금 저장소는 **앱 MVP 1차 코드**입니다. 서버(수집·지오코딩·근접 API·FCM)는 아직 없고,
> 서버 주소를 넣지 않으면 앱은 **예시 데이터(가상의 인물)** 로 돌며 화면마다 "예시 데이터입니다" 띠를 띄웁니다.

## 모듈 구조

| 모듈 | 하는 일 |
|---|---|
| `:core:model` | 순수 Kotlin. 거리·등급 판단, 우선순위, 위젯 상태, 잠금화면 교체 규칙, 동기화 계획. 단위 테스트 32개 |
| `:core:ui` | Compose 테마(시안 색), 공통 컴포넌트(사진/실루엣, "지금 찾는 중" 띠, 카드 줄, 출처 표기) |
| `:core:data` | Room 캐시, 암호화 DataStore(Tink + Android Keystore), OkHttp API, 예시 데이터 API, 안전Dream 직접 받기(개인 테스트), 사진 저장소 |
| `:core:sync` | 동기화 엔진(WorkManager 직렬화), FCM 변경 신호 수신, 대략 위치 1km 이동 감지, 부팅 복구, 동의 기록 |
| `:widget` | Glance 홈 위젯 2x2 / 4x2 / 4x4, 상태 화면(위치 없음·없음·확인 지연·사진 가림) |
| `:lockscreen` | 잠금화면 카드 그리기, 교체·복원(`FLAG_LOCK`만, 백업 제외) |
| `:feature:onboarding` | 시작(만 14세 확인), 위치 안내(눈에 띄는 공개 + 필수 동의 2개), 권한 순서 |
| `:feature:cases` | 근처 목록(현재 위치/집/직장 탭), 상세, "봤어요"(182 다이얼러) |
| `:feature:settings` | 위치 방식, 저장한 동네, 반경, 잠금화면, 동의 철회, 전체 삭제 |
| `:app` | 앱 진입점, 화면 이동, 위젯 주소(`missingwidget://case/{id}` 등) |

## 빌드

필요한 것: JDK 17, Android SDK(compileSdk 37). Google Maven(`dl.google.com`)에 접속할 수 있어야 합니다.

```bash
./gradlew :core:model:test        # 규칙 테스트 (안드로이드 SDK 없이도 돔)
./gradlew testDebugUnitTest       # 안드로이드 모듈 단위 테스트
./gradlew assembleDebug           # app/build/outputs/apk/debug/
```

GitHub Actions(`.github/workflows/android.yml`)가 푸시마다 같은 순서로 돌고 APK를 올립니다.

### 서버 주소

`local.properties` 또는 Gradle 속성에 넣습니다. 비워 두면 예시 데이터로 돕니다.

```properties
missingApiBaseUrl=https://api.example.org/
```

### 개인 테스트: 안전Dream에서 직접 받기

서버 없이 내 폰에서 실제 자료를 보고 싶을 때 씁니다. 안전Dream Open API 인증키를 넣으면,
앱이 30분에 한 번 전국 목록(최근 1년 실종 + 최근 실종경보)을 받아 폰 안에서 동네 좌표를 찾고 근처만 고릅니다.
내 위치는 어디에도 보내지 않습니다.

- GitHub: 저장소 Settings → Secrets and variables → Actions에 `SAFE182_ESNTL_ID`, `SAFE182_AUTH_KEY`
- 로컬: `local.properties`에 `safe182EsntlId=...`, `safe182AuthKey=...`

키가 APK 안에 들어가므로 **이 빌드는 다른 사람에게 주면 안 됩니다.** 릴리스 빌드에는 키를 넣지 않습니다.
설정 화면 아래 "자료" 칸에 받은 건수, 위치 확인 건수, 사진 성공·실패, 오류가 보입니다.

### 동네 목록 (동네 정하기 검색)

설정의 "동네 정하기"는 앱에 넣은 전국 행정동 목록에서 기기 안에서만 찾습니다. 검색어는 밖으로 나가지 않습니다.
목록은 빌드 때 만듭니다(CI가 자동으로 실행). 로컬에서는:

```bash
python3 tools/dongs/build_dongs.py --version ver20261001 --out feature/settings/src/main/assets/dongs.json
```

자료: 통계청 SGIS 행정동 경계를 정리한 [vuski/admdongkor](https://github.com/vuski/admdongkor) (데이터 CC BY 4.0).
좌표는 경계의 무게중심입니다. 목록 파일이 없으면 개발용 예시(`dongs_sample.json`, 서울 일부)를 씁니다.

**도로명 주소 검색**(개인 테스트용): 카카오 주소 검색 REST API 키를 넣으면 "도로명 주소" 칸이 켜집니다.
입력한 주소는 카카오로 보내지고, 결과의 행정동 코드로 위 목록의 동네를 찾아 **동네만** 저장합니다(정확한 주소·좌표는 저장하지 않음).

- 키 받기: Kakao Developers에서 앱 생성 → 카카오맵 → 사용 설정 ON → 앱 키의 REST API 키
- GitHub 비밀값 `KAKAO_REST_API_KEY`, 로컬은 `local.properties`의 `kakaoRestApiKey=...`
- 키가 APK에 들어가므로 배포용은 서버를 거쳐야 합니다. 릴리스 빌드에는 넣지 않습니다.

### Firebase (변경 신호)

`app/google-services.json`을 두면 FCM 플러그인이 자동으로 붙습니다. 이 파일은 저장소에 올리지 않습니다(`.gitignore`).
없으면 15분 주기 동기화만으로 돕니다.

## 개인정보 원칙 (코드에 반영된 것)

- 정밀 위치 권한은 매니페스트에서 제거하고 **대략 위치만** 씁니다. 저장 전 소수점 둘째 자리로 자릅니다.
- 기기에는 **마지막 위치 하나만** 암호화해 둡니다. 이동 기록은 남기지 않습니다.
- 위치는 근접 API 요청 본문으로만 보내고(주소줄·로그에 남지 않게), 서버는 저장하지 않는 것을 전제로 합니다.
- 클라우드 백업·기기 이전에서 모든 데이터를 뺍니다. 잠금화면 그림도 `allowBackup=false`로 넣습니다.
- "봤어요"는 다이얼러에 182만 넣고, 누른 기록을 남기지 않습니다.
- 경찰청 자료의 항목(성명, 나이, 성별, 발생일, 발생장소, 착의, 키, 몸무게, 체격·얼굴·머리, 신체특징, 대상구분, 사진)은 모두 앱에 보여 줍니다. 대상구분과 번지까지의 발생장소는 상세 화면에만, 목록·위젯·잠금화면에는 동네 이름까지만 씁니다.

## 남은 일 (TODO)

- [ ] **서버**: 안전Dream 수집, 지오코딩·등급, `POST /v1/nearby`, `GET /v1/changes`, 사진 프록시, FCM 토픽 발송
- [ ] **약관 문구**: 위치기반서비스 이용약관·개인위치정보 동의문은 초안입니다. 위치정보사업자 신고 내용과 맞춰 확정
- [ ] **Play 신고**: 백그라운드 위치 권한 선언서와 시연 영상, 데이터 보안 양식
- [ ] **아이콘·위젯 미리보기 이미지**: 지금은 임시 벡터
- [ ] 기기 테스트: 삼성 One UI 잠금화면 동작, 위젯 크기별 글자 넘침, Doze 상태 동기화
