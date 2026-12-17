package app.missingwidget.core.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * 디자인 시안 E "한 사람씩 넘기기"의 색.
 * 따뜻한 흰 바탕에 거의 검은 글자, 강조는 "지금 찾는 중" 띠의 주황 하나뿐이다.
 * 사진과 이름이 화면의 주인공이라 다른 색은 쓰지 않는다.
 */
object MwColors {
    val Ground = Color(0xFFFAFAF7)
    val Surface = Color(0xFFFFFFFF)
    val Ink = Color(0xFF111111)
    val Ink2 = Color(0xFF2A2A27)
    val Muted = Color(0xFF4F4F4A)
    val Subtle = Color(0xFF5F5F5A)
    val Line = Color(0xFFE4E3DD)
    val Track = Color(0xFFEDECE6)
    val DotOff = Color(0xFFC9C8C2)

    /** 주 버튼("봤어요 · 182")은 검정. */
    val Accent = Color(0xFF111111)
    val AccentSoft = Color(0xFFEFEEE8)
    val AccentOnSoft = Color(0xFF111111)
    val ScriptBg = Color(0xFFEFEEE8)
    val ScriptText = Color(0xFF2A2A27)

    /** "지금 찾는 중" 띠. 흰 글자와 4.5:1 이상. */
    val NowBg = Color(0xFFC8451A)
    val NowText = Color(0xFFFFFFFF)

    /** 권한 안내처럼 눈여겨볼 문장. 띠보다 조용하게. */
    val WarnBg = Color(0xFFF6EEE4)
    val WarnText = Color(0xFF8A3A12)

    val Destructive = Color(0xFFA3361F)
    val PhotoBg = Color(0xFFDCD7CF)
    val PhotoFigure = Color(0xFFB4ADA3)

    /** 사진이 없을 때 성 한 글자를 크게 쓰는 칸. */
    val NoPhotoBg = Color(0xFFECEAE3)
    val NoPhotoText = Color(0xFF3A3A36)

    // 위젯·잠금화면(어두운 면)
    val Dark = Color(0xFF1E1E1C)
    val DarkPhotoBg = Color(0xFF3A3936)
    val DarkPhotoFigure = Color(0xFF5E5C57)
    val DarkText = Color(0xFFE2E1DC)
    val DarkMuted = Color(0xFFB4B3AD)
    val DarkNowBg = Color(0xFFC8451A)
    val DarkNowText = Color(0xFFFFFFFF)
}

/** IBM Plex Sans KR (SIL OFL 1.1, core/ui/licenses). 500은 가까운 400을, 800은 700을 쓴다. */
val PlexSansKr = FontFamily(
    Font(R.font.ibm_plex_sans_kr_regular, FontWeight.Normal),
    Font(R.font.ibm_plex_sans_kr_semibold, FontWeight.SemiBold),
    Font(R.font.ibm_plex_sans_kr_bold, FontWeight.Bold),
)

private val colors = lightColorScheme(
    primary = MwColors.Accent,
    onPrimary = Color.White,
    primaryContainer = MwColors.AccentSoft,
    onPrimaryContainer = MwColors.AccentOnSoft,
    secondary = MwColors.Ink,
    onSecondary = Color.White,
    background = MwColors.Ground,
    onBackground = MwColors.Ink,
    surface = MwColors.Surface,
    onSurface = MwColors.Ink,
    surfaceVariant = MwColors.Track,
    onSurfaceVariant = MwColors.Muted,
    outline = MwColors.Line,
    error = MwColors.Destructive,
)

private fun style(size: Int, line: Int, weight: FontWeight = FontWeight.Normal, tracking: Double = 0.0) =
    TextStyle(fontFamily = PlexSansKr, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = tracking.sp)

private val typography = Typography(
    /** 넘기기 화면의 이름. 시안의 가장 큰 글자. */
    displaySmall = style(36, 44, FontWeight.Bold, -1.0),
    headlineMedium = style(26, 34, FontWeight.Bold, -0.4),
    headlineSmall = style(24, 32, FontWeight.Bold, -0.4),
    titleLarge = style(21, 29, FontWeight.Bold, -0.3),
    titleMedium = style(16, 23, FontWeight.Bold),
    titleSmall = style(15, 21, FontWeight.Bold),
    bodyLarge = style(16, 25),
    bodyMedium = style(15, 23),
    bodySmall = style(14, 21),
    labelLarge = style(16, 22, FontWeight.Bold),
    labelMedium = style(14, 19, FontWeight.SemiBold),
    labelSmall = style(13, 18),
)

@Composable
fun MissingTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, typography = typography, content = content)
}
