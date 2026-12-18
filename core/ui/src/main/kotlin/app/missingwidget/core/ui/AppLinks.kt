package app.missingwidget.core.ui

/**
 * 앱 밖으로 여는 고정 주소.
 * - 개인정보처리방침은 중계와 같은 GitHub Pages에 올린다(tools/relay/pages/privacy). Google Play 등록에 같은 주소를 쓴다.
 *   Play 정책상 앱 안에서도 열 수 있어야 한다.
 * - 정부 정보를 다루는 앱은 원본 출처를 앱 안에서 확인할 수 있게 하고, 정부 기관이 아님을 밝혀야 한다(Play 정책).
 */
object AppLinks {
    const val PRIVACY_POLICY = "https://ai-time-extender.github.io/missing-widget-andro/privacy/"
    const val SAFE182 = "https://www.safe182.go.kr"

    /** 정부 기관 앱이 아님을 밝히는 한 줄. 시작 화면·설정·스토어 설명에 같은 뜻으로 쓴다. */
    const val NOT_GOVERNMENT = "경찰청이나 정부 기관이 만든 앱이 아니에요. 경찰청 안전Dream이 공개한 자료를 비상업적으로 보여 줘요."
}
