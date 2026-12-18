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
| `:core:model` | 순수 Kotlin. 거리·등급 판단, 우선순위, 위젯 상태, 사진 칸 규칙, 잠금화면 교체 규칙, 동기화 계획. 단위 테스트 38개 |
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
저장소가 공개라 CI가 만드는 APK에는 안전Dream·카카오 키를 넣지 않고, 배포판처럼 중계에서 자료를 받습니다.

## 배포 (GitHub Releases)

배포판은 **인증키 없이** 중계에서 자료를 받고, 정식 서명으로 GitHub Releases에 올라갑니다.

```
안전Dream ──(30분마다, 키는 Actions 비밀값)──> relay.yml ──> GitHub Pages: v1/latest.json ──> 앱
```

- **중계** (`.github/workflows/relay.yml`, `tools/relay/fetch_safe182.py`): 기본 브랜치에서 30분마다 돌며
  앱의 직접 받기와 같은 범위(최근 1년 실종 + 7일 실종경보)를 받아 `https://<owner>.github.io/<repo>/v1/latest.json`에 올립니다.
  경찰청 응답 모양을 그대로 두고, 응답 안의 사진(base64)만 `v1/photos/`의 파일로 떼어 냅니다.
  쓰는 사람이 늘어도 안전Dream 호출은 이 작업 하나만큼입니다. 받기에 실패하면 앞 자료가 그대로 남습니다.
  - 앱은 10분 캐시 + ETag로 같은 파일을 다시 받지 않고, 중계 자료가 3시간 넘게 그대로면 실패로 봅니다(위젯 "확인 지연").
  - 공개 저장소는 60일 동안 커밋이 없으면 GitHub이 예약 작업을 멈춥니다. Actions 탭에서 다시 켜면 됩니다.
- **릴리스** (`.github/workflows/release.yml`): `v1.2.3` 꼴 태그를 올리면 `assembleRelease`로 서명한 APK를 만들어
  Releases에 올립니다. 버전 코드는 `1*10000 + 2*100 + 3`. 태그에 `-`가 있으면 미리보기로 올립니다.
  ```bash
  git tag v0.2.0 && git push origin v0.2.0
  ```
  웹에서 해도 됩니다: Releases → Draft a new release → Choose a tag에 `v0.2.0`을 새로 만들고(대상 `app-mvp-scaffold`)
  Publish release. 워크플로가 빌드를 마치면 그 릴리스에 APK를 붙이고, 글이 비어 있으면 설치 안내를 채웁니다.
- **서명 키**: 저장소에 두지 않습니다. Actions 비밀값 `RELEASE_KEYSTORE_BASE64`(PKCS12 파일을 base64로),
  `RELEASE_KEYSTORE_PASSWORD`(저장소·키 비밀번호, 별칭은 `release`). 이 키를 잃으면 같은 앱으로 업데이트할 수 없으니
  따로 보관합니다. 디버그 서명과 다르므로 테스트 앱을 깔았던 폰은 한 번 지우고 설치해야 합니다.
- 배포판에는 카카오 키도 넣지 않아 "도로명 주소" 검색이 꺼지고, "동 이름" 검색(앱 안 목록)만 씁니다.
- 안전Dream Open API 이용약관: 비상업 목적만(5조), 인증키는 남에게 주거나 공개할 수 없음(6조), "자료 출처: 경찰청" 표기.

### Google Play

- **올릴 파일**: 릴리스 워크플로가 APK와 함께 같은 키로 서명한 AAB(`missing-widget-<버전>.aab`)를 만듭니다.
  AAB는 폰에 바로 깔 수 없으므로 릴리스 페이지에는 붙이지 않고, Actions 실행 결과(아티팩트, 30일 보관)에만 둡니다.
  Play Console에 처음 올리면 이 키가 업로드 키로 등록됩니다. 버전 코드는 태그에서 계산하므로 Play에 올릴 때마다 태그 버전을 올립니다.
- **개인정보처리방침**: `tools/relay/pages/privacy/index.html`. 중계 작업이 Pages에 함께 올려
  `https://<owner>.github.io/<repo>/privacy/`에서 열립니다. 앱의 설정 > 앱 정보에서도 엽니다(`AppLinks`).
  Firebase(FCM)를 켜거나 서버를 붙이는 등 기기 밖으로 보내는 정보가 생기면 이 방침과 Play 데이터 보안 양식을 함께 고쳐야 합니다.
- **스토어 등록 문구**: `fastlane/metadata/android/ko-KR/` (제목, 짧은 설명, 자세한 설명).
- **정부 정보 정책**: 정부 기관이 아닌 앱이 정부 자료를 보여 주므로, 스토어 설명과 앱(시작 화면, 설정 > 앱 정보)에
  출처 링크와 "정부 기관 앱이 아님"을 밝혀 둡니다.
- **백그라운드 위치**: Play Console의 민감한 권한 선언과 시연 영상이 필요합니다. 승인되지 않으면 "항상 허용" 없이
  (앱을 열 때 위치 + 저장한 동네) 내는 빌드로 바꿔야 합니다.

### 서버·중계 주소

`local.properties` 또는 Gradle 속성에 넣습니다. 모두 비워 두면 예시 데이터로 돕니다.
고르는 순서: 서버 주소 → 안전Dream 키(직접 받기) → 중계 주소 → 예시 데이터.

```properties
missingApiBaseUrl=https://api.example.org/
missingRelayUrl=https://<owner>.github.io/<repo>/
```

### 개인 테스트: 안전Dream에서 직접 받기

서버 없이 내 폰에서 실제 자료를 보고 싶을 때 씁니다. 안전Dream Open API 인증키를 넣으면,
앱이 30분에 한 번 전국 목록(최근 1년 실종 + 최근 실종경보)을 받아 폰 안에서 동네 좌표를 찾고 근처만 고릅니다.
내 위치는 어디에도 보내지 않습니다.

- 로컬: `local.properties`에 `safe182EsntlId=...`, `safe182AuthKey=...`
- GitHub 비밀값 `SAFE182_ESNTL_ID`, `SAFE182_AUTH_KEY`는 중계(relay.yml)만 씁니다. CI 빌드에는 넣지 않습니다.

키가 APK 안에 들어가므로 **이 빌드는 다른 사람에게 주면 안 됩니다**(안전Dream 약관 6조). 릴리스 빌드에는 키를 넣지 않습니다.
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
- 로컬 `local.properties`의 `kakaoRestApiKey=...` (CI 빌드와 배포판에는 넣지 않습니다)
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
- 사진은 어느 화면에서도 자르지 않습니다. 넘기기·상세·위젯·잠금화면 모두 같은 세로 3:4 칸에 사진 전체를 넣고, 비율이 다른 사진은 남는 곳을 바탕색으로 둡니다. 사진 위에는 이름이나 "지금 찾는 중" 같은 글자를 얹지 않습니다.

## 남은 일 (TODO)

- [ ] **서버**: 안전Dream 수집, 지오코딩·등급, `POST /v1/nearby`, `GET /v1/changes`, 사진 프록시, FCM 토픽 발송
- [ ] **약관 문구**: 위치기반서비스 이용약관·개인위치정보 동의문은 초안입니다. 위치정보사업자 신고 내용과 맞춰 확정
- [ ] **Play 신고**: 백그라운드 위치 권한 선언서와 시연 영상, 데이터 보안 양식
- [ ] **아이콘·위젯 미리보기 이미지**: 지금은 임시 벡터
- [ ] 기기 테스트: 삼성 One UI 잠금화면 동작, 위젯 크기별 글자 넘침, Doze 상태 동기화
