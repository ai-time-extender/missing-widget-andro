package app.missingwidget.core.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * UI 시안의 색. 조용한 무채색 바탕에 파란색 하나만 강조로 쓴다.
 * 빨간색과 경고 연출은 쓰지 않는다. "지금 찾는 중"은 차분한 황토색.
 * 글꼴은 시스템 기본(한글은 Noto Sans CJK)을 쓴다.
 */
object MwColors {
    val Ground = Color(0xFFF4F5F7)
    val Surface = Color(0xFFFFFFFF)
    val Ink = Color(0xFF16181B)
    val Ink2 = Color(0xFF2B2F35)
    val Muted = Color(0xFF4A4F57)
    val Subtle = Color(0xFF5D636C)
    val Line = Color(0xFFE6E8EC)
    val Track = Color(0xFFE6E8EC)
    val Accent = Color(0xFF2350C8)
    val AccentSoft = Color(0xFFE3E9F8)
    val AccentOnSoft = Color(0xFF1E46B4)
    val ScriptBg = Color(0xFFE9EDF7)
    val ScriptText = Color(0xFF1F2A44)
    val NowBg = Color(0xFFFCEBD2)
    val NowText = Color(0xFF7A4600)
    val Destructive = Color(0xFFA3361F)
    val PhotoBg = Color(0xFFDDE0E5)
    val PhotoFigure = Color(0xFFB7BCC4)

    // 위젯·잠금화면(어두운 면)
    val Dark = Color(0xFF202327)
    val DarkPhotoBg = Color(0xFF3A3F47)
    val DarkPhotoFigure = Color(0xFF5B626C)
    val DarkText = Color(0xFFD5D8DD)
    val DarkMuted = Color(0xFFAEB3BB)
    val DarkNowBg = Color(0xFF4A3A22)
    val DarkNowText = Color(0xFFFFE2B8)
}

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

private val typography = Typography(
    headlineMedium = TextStyle(fontSize = 26.sp, lineHeight = 35.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    headlineSmall = TextStyle(fontSize = 24.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontSize = 22.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    titleMedium = TextStyle(fontSize = 15.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold),
    titleSmall = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 19.sp),
    labelSmall = TextStyle(fontSize = 12.sp, lineHeight = 17.sp),
    labelMedium = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
    labelLarge = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold),
)

@Composable
fun MissingTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, typography = typography, content = content)
}
