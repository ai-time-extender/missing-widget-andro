package app.missingwidget.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.state.GlanceStateDefinition
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import app.missingwidget.core.model.CaseCard
import app.missingwidget.core.model.WidgetDisplay
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetEntryPoint {
    fun modelLoader(): WidgetModelLoader
}

/**
 * 홈 위젯 3종(2x2, 4x2, 4x4)을 한 위젯에 담는다. 디자인 시안 E "한 사람씩 넘기기".
 * 그리기는 항상 기기 DB만 보고, 네트워크는 동기화 작업이 맡는다.
 */
class NearbyWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(SMALL, WIDE, LARGE))
    override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val model = EntryPointAccessors.fromApplication(context.applicationContext, WidgetEntryPoint::class.java)
            .modelLoader()
            .load()
        provideContent {
            val index = currentState<Preferences>()[INDEX_KEY] ?: 0
            WidgetContent(model, index)
        }
    }

    companion object {
        val SMALL = DpSize(110.dp, 110.dp)
        val WIDE = DpSize(250.dp, 110.dp)
        val LARGE = DpSize(250.dp, 250.dp)
        internal val INDEX_KEY = intPreferencesKey("card_index")
    }
}

/** 4x2·4x4의 "다음": 기기 안의 순번만 바꿔 다시 그린다. 네트워크를 쓰지 않는다. */
class NextCardAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        updateAppWidgetState(context, glanceId) { prefs ->
            prefs[NearbyWidget.INDEX_KEY] = (prefs[NearbyWidget.INDEX_KEY] ?: 0) + 1
        }
        NearbyWidget().update(context, glanceId)
    }
}

private object WColors {
    val Bg = Color(0xFF1E1E1C)
    val PhotoBg = Color(0xFF3A3936)
    val Text = Color(0xFFFFFFFF)
    val Body = Color(0xFFE2E1DC)
    val Muted = Color(0xFFB4B3AD)
    val Initial = Color(0xFF8C8A84)
    val NowBg = Color(0xFFC8451A)
    val NowText = Color(0xFFFFFFFF)
    val Button = Color(0xFFFFFFFF)
    val ButtonText = Color(0xFF111111)
    val Button2 = Color(0xFF3A3936)
}

private fun fixed(color: Color) = ColorProvider(day = color, night = color)

private fun style(color: Color, size: Int, bold: Boolean = false) =
    TextStyle(color = fixed(color), fontSize = size.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)

/**
 * 위젯에서 앱 화면을 여는 주소. 새 작업으로 깨끗하게 열어
 * 내비게이션이 "목록 → 상세" 뒤로 가기 순서를 만들어 주게 한다.
 */
private fun deepLink(context: Context, path: String): Action =
    actionStartActivity(
        Intent(Intent.ACTION_VIEW, Uri.parse("missingwidget://$path"))
            .setPackage(context.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
    )

private val monthDay = DateTimeFormatter.ofPattern("M월 d일")
private val clockTime = DateTimeFormatter.ofPattern("HH:mm")

private fun date(iso: String) = runCatching { LocalDate.parse(iso).format(monthDay) }.getOrDefault(iso)
private fun time(epochMs: Long) = Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).format(clockTime)

private val unknownDress = setOf("", "옷차림 정보 없음", "불상", "미상", "기타", "-", "null")

/** 경찰청 자료에 옷차림이 실제로 있을 때만. */
private val CaseCard.dress: String? get() = dressSummary.trim().takeUnless { it in unknownDress }
private val CaseCard.initial: String
    get() = maskedName.trim().let { if (it.isEmpty()) "?" else it.substring(0, it.offsetByCodePoints(0, 1)) }

/**
 * 디자인 시안 E "한 사람씩 넘기기"의 위젯. 크기와 상관없이 한 번에 한 사람만 크게 보여주고,
 * 4×2 이상에서는 "다음"으로 넘긴다. 거리와 지도는 없다.
 */
@Composable
private fun WidgetContent(model: WidgetModel, index: Int) {
    val context = LocalContext.current
    val size = LocalSize.current
    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(WColors.Bg)
            .cornerRadius(24.dp)
            .clickable(deepLink(context, "home")),
    ) {
        when (val display = model.display) {
            WidgetDisplay.NoLocation -> Message(
                title = "위치를 확인할 수 없어요",
                body = "위치 권한을 켜거나 동네를 저장해 주세요",
                button = "앱 열기" to deepLink(context, "settings"),
            )
            WidgetDisplay.PhotosHidden -> Message(
                title = "사진을 잠시 가렸어요",
                body = "하루 넘게 확인하지 못해, 이미 찾았을 수도 있어요.",
                button = "새로 고침" to deepLink(context, "home"),
            )
            is WidgetDisplay.Empty -> Message(
                title = "근처에서 찾고 있는 사람이 없어요",
                body = listOfNotNull(display.areaLabel, display.checkedAt?.let { "${time(it)} 확인" }).joinToString(" · ")
                    .ifEmpty { "확인 중이에요" },
                button = null,
            )
            is WidgetDisplay.Cards -> {
                val position = index.mod(display.cards.size)
                val card = display.cards[position]
                when {
                    size.height >= 220.dp -> LargeLayout(model, display, card, position)
                    size.width >= 220.dp -> WideLayout(model, display, card, position)
                    else -> SmallLayout(model, card)
                }
            }
        }
    }
}

@Composable
private fun Message(title: String, body: String, button: Pair<String, Action>?) {
    Column(modifier = GlanceModifier.fillMaxSize().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = style(WColors.Text, 16, bold = true), maxLines = 2)
        Spacer(GlanceModifier.height(6.dp))
        Text(body, style = style(WColors.Muted, 12), maxLines = 2)
        if (button != null) {
            Spacer(GlanceModifier.height(10.dp))
            Pill(button.first, button.second)
        }
    }
}

@Composable
private fun Pill(label: String, action: Action, modifier: GlanceModifier = GlanceModifier, dark: Boolean = false) {
    Box(
        modifier = modifier
            .height(34.dp)
            .background(if (dark) WColors.Button2 else WColors.Button)
            .cornerRadius(17.dp)
            .padding(horizontal = 14.dp)
            .clickable(action),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = style(if (dark) WColors.Text else WColors.ButtonText, 13, bold = true), maxLines = 1)
    }
}

@Composable
private fun NowTag(day: Int?) {
    Box(GlanceModifier.background(WColors.NowBg).cornerRadius(11.dp).padding(horizontal = 9.dp, vertical = 2.dp)) {
        Text(if (day != null && day >= 1) "지금 찾는 중 · ${day}일째" else "지금 찾는 중", style = style(WColors.NowText, 11, bold = true), maxLines = 1)
    }
}

private fun dayOfSearch(card: CaseCard, now: Long): Int? = runCatching {
    val today = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate()
    ChronoUnit.DAYS.between(LocalDate.parse(card.occurredOn), today).toInt() + 1
}.getOrNull()

/** 사진 칸. 사진이 있으면 꽉 채우고, 경찰청 자료에 사진이 없으면 성 한 글자, 아직 못 받았으면 실루엣. */
@Composable
private fun Photo(model: WidgetModel, card: CaseCard, modifier: GlanceModifier, initialSize: Int) {
    val bitmap = model.mediumPhotos[card.id] ?: model.smallPhotos[card.id]
    when {
        bitmap != null -> Image(
            provider = ImageProvider(bitmap),
            contentDescription = "${card.maskedName} 사진",
            contentScale = ContentScale.Crop,
            modifier = modifier.background(WColors.PhotoBg),
        )
        card.photoToken == null -> Box(modifier.background(WColors.PhotoBg), contentAlignment = Alignment.Center) {
            Text(card.initial, style = style(WColors.Initial, initialSize, bold = true))
        }
        else -> Image(
            provider = ImageProvider(R.drawable.widget_silhouette),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier.background(WColors.PhotoBg),
        )
    }
}

@Composable
private fun Fade(resId: Int) {
    Image(
        provider = ImageProvider(resId),
        contentDescription = null,
        contentScale = ContentScale.FillBounds,
        modifier = GlanceModifier.fillMaxSize(),
    )
}

/** 2×2: 사진을 꽉 채우고 아래에 이름과 동네. */
@Composable
private fun SmallLayout(model: WidgetModel, card: CaseCard) {
    val context = LocalContext.current
    Box(modifier = GlanceModifier.fillMaxSize().clickable(deepLink(context, "case/${card.id}"))) {
        Photo(model, card, GlanceModifier.fillMaxSize(), initialSize = 56)
        Fade(R.drawable.widget_fade_bottom)
        Column(GlanceModifier.fillMaxSize().padding(12.dp)) {
            if (card.isSearchingNow(model.now)) NowTag(null)
            Spacer(GlanceModifier.defaultWeight())
            Text("${card.maskedName} ${card.ageAtMissing}세", style = style(WColors.Text, 18, bold = true), maxLines = 1)
            Text(
                listOfNotNull(card.geo.areaLabel, card.dress).joinToString(" · "),
                style = style(WColors.Body, 11),
                maxLines = 1,
            )
        }
    }
}

/** 4×2: 왼쪽에 큰 이름과 옷차림, 오른쪽에 사진. "봤어요 182", "다음". */
@Composable
private fun WideLayout(model: WidgetModel, display: WidgetDisplay.Cards, card: CaseCard, position: Int) {
    val context = LocalContext.current
    val size = LocalSize.current
    Box(modifier = GlanceModifier.fillMaxSize().clickable(deepLink(context, "case/${card.id}"))) {
        Row(GlanceModifier.fillMaxSize()) {
            Spacer(GlanceModifier.defaultWeight())
            Photo(model, card, GlanceModifier.width(size.width * 0.5f).fillMaxHeight(), initialSize = 52)
        }
        Fade(R.drawable.widget_fade_left)
        Column(GlanceModifier.width(size.width * 0.66f).fillMaxHeight().padding(start = 16.dp, top = 14.dp, bottom = 14.dp)) {
            when {
                display.stale -> Text("확인 지연 · ${display.checkedAt?.let { time(it) } ?: "-"} 정보", style = style(WColors.Body, 11), maxLines = 1)
                card.isSearchingNow(model.now) -> NowTag(dayOfSearch(card, model.now))
                display.cards.size > 1 -> Text("${position + 1} / ${display.cards.size}", style = style(WColors.Muted, 11, bold = true))
            }
            Spacer(GlanceModifier.defaultWeight())
            Text("${card.maskedName} ${card.ageAtMissing}세", style = style(WColors.Text, 24, bold = true), maxLines = 1)
            Text(card.dress ?: "옷차림 정보 없음", style = style(if (card.dress != null) WColors.Body else WColors.Muted, 13), maxLines = 1)
            Text("${card.geo.areaLabel} · ${date(card.occurredOn)}", style = style(WColors.Muted, 11), maxLines = 1)
            Spacer(GlanceModifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Pill("봤어요 182", deepLink(context, "seen/${card.id}"))
                if (display.cards.size > 1) {
                    Spacer(GlanceModifier.width(6.dp))
                    Pill("다음", actionRunCallback<NextCardAction>(), dark = true)
                }
            }
        }
    }
}

/** 4×4: 위에 큰 사진과 이름, 아래에 옷차림과 버튼. */
@Composable
private fun LargeLayout(model: WidgetModel, display: WidgetDisplay.Cards, card: CaseCard, position: Int) {
    val context = LocalContext.current
    Column(modifier = GlanceModifier.fillMaxSize().clickable(deepLink(context, "case/${card.id}"))) {
        Box(GlanceModifier.fillMaxWidth().defaultWeight()) {
            Photo(model, card, GlanceModifier.fillMaxSize(), initialSize = 96)
            Fade(R.drawable.widget_fade_bottom)
            Column(GlanceModifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 10.dp)) {
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (card.isSearchingNow(model.now)) NowTag(dayOfSearch(card, model.now))
                    Spacer(GlanceModifier.defaultWeight())
                    Text(
                        if (display.stale) "확인 지연" else if (display.cards.size > 1) "${position + 1} / ${display.cards.size}" else "",
                        style = style(WColors.Body, 11, bold = true),
                    )
                }
                Spacer(GlanceModifier.defaultWeight())
                Text("${card.maskedName} ${card.ageLabel}", style = style(WColors.Text, 26, bold = true), maxLines = 1)
                Text("${card.geo.areaLabel} · ${date(card.occurredOn)}", style = style(WColors.Body, 12), maxLines = 1)
            }
        }
        Column(GlanceModifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 14.dp)) {
            Text(card.dress ?: "옷차림 정보 없음", style = style(if (card.dress != null) WColors.Text else WColors.Muted, 14, bold = card.dress != null), maxLines = 2)
            Spacer(GlanceModifier.height(10.dp))
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Pill("봤어요 182", deepLink(context, "seen/${card.id}"), GlanceModifier.defaultWeight())
                if (display.cards.size > 1) {
                    Spacer(GlanceModifier.width(8.dp))
                    Pill("다음", actionRunCallback<NextCardAction>(), dark = true)
                }
            }
            Spacer(GlanceModifier.height(6.dp))
            Text("자료 출처: 경찰청", style = style(WColors.Muted, 10))
        }
    }
}
