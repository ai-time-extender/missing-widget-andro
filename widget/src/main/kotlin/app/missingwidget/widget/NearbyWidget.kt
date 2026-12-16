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

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetEntryPoint {
    fun modelLoader(): WidgetModelLoader
}

/**
 * 홈 위젯 3종(2x2, 4x2, 4x4)을 한 위젯에 담는다. 시안 "홈 위젯 3종", "위젯 상태".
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

/** 4x2의 "다음": 기기 안의 순번만 바꿔 다시 그린다. 네트워크를 쓰지 않는다. */
class NextCardAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        updateAppWidgetState(context, glanceId) { prefs ->
            prefs[NearbyWidget.INDEX_KEY] = (prefs[NearbyWidget.INDEX_KEY] ?: 0) + 1
        }
        NearbyWidget().update(context, glanceId)
    }
}

private object WColors {
    val Bg = Color(0xFF202327)
    val PhotoBg = Color(0xFF3A3F47)
    val Line = Color(0xFF33373D)
    val Text = Color(0xFFFFFFFF)
    val Body = Color(0xFFD5D8DD)
    val Muted = Color(0xFFAEB3BB)
    val NowBg = Color(0xFF4A3A22)
    val NowText = Color(0xFFFFE2B8)
    val Check = Color(0xFF8FB0F5)
    val Button = Color(0xFFFFFFFF)
    val ButtonText = Color(0xFF16181B)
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
                title = "근처 실종 신고 없음",
                body = listOfNotNull(display.areaLabel, display.checkedAt?.let { "${time(it)} 확인" }).joinToString(" · ")
                    .ifEmpty { "확인 중이에요" },
                button = null,
            )
            is WidgetDisplay.Cards -> when {
                size.height >= 220.dp -> ListLayout(model, display)
                size.width >= 220.dp -> WideLayout(model, display, display.cards[index.mod(display.cards.size)])
                else -> SmallLayout(model, display.cards.first())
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
private fun Pill(label: String, action: Action, modifier: GlanceModifier = GlanceModifier) {
    Box(
        modifier = modifier
            .height(32.dp)
            .background(WColors.Button)
            .cornerRadius(16.dp)
            .padding(horizontal = 14.dp)
            .clickable(action),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = style(WColors.ButtonText, 13, bold = true))
    }
}

@Composable
private fun NowTag() {
    Box(GlanceModifier.background(WColors.NowBg).cornerRadius(5.dp).padding(horizontal = 6.dp, vertical = 1.dp)) {
        Text("지금 찾는 중", style = style(WColors.NowText, 11))
    }
}

@Composable
private fun Photo(model: WidgetModel, card: CaseCard, medium: Boolean, modifier: GlanceModifier) {
    val bitmap = (if (medium) model.mediumPhotos[card.id] else null) ?: model.smallPhotos[card.id] ?: model.mediumPhotos[card.id]
    val provider = if (bitmap != null) ImageProvider(bitmap) else ImageProvider(R.drawable.widget_silhouette)
    Image(
        provider = provider,
        contentDescription = "${card.maskedName} 사진",
        contentScale = ContentScale.Crop,
        modifier = modifier.background(WColors.PhotoBg).cornerRadius(12.dp),
    )
}

/** 2x2: 사진 1장, 착의 1줄, 동네 */
@Composable
private fun SmallLayout(model: WidgetModel, card: CaseCard) {
    val context = LocalContext.current
    Column(modifier = GlanceModifier.fillMaxSize().clickable(deepLink(context, "case/${card.id}"))) {
        Box(GlanceModifier.fillMaxWidth().defaultWeight()) {
            Photo(model, card, medium = false, modifier = GlanceModifier.fillMaxSize())
            if (card.isSearchingNow(model.now)) {
                Box(GlanceModifier.padding(8.dp)) { NowTag() }
            }
        }
        Column(GlanceModifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(card.dressSummary, style = style(WColors.Text, 13, bold = true), maxLines = 1)
            Text("${card.geo.areaLabel} · ${card.ageLabel}", style = style(WColors.Muted, 11), maxLines = 1)
        }
    }
}

/** 4x2: 사진, 착의 2줄, 나이·키·동네, "봤어요", "다음" */
@Composable
private fun WideLayout(model: WidgetModel, display: WidgetDisplay.Cards, card: CaseCard) {
    val context = LocalContext.current
    Row(modifier = GlanceModifier.fillMaxSize().padding(14.dp).clickable(deepLink(context, "case/${card.id}"))) {
        Photo(model, card, medium = true, modifier = GlanceModifier.width(104.dp).fillMaxHeight())
        Spacer(GlanceModifier.width(14.dp))
        Column(GlanceModifier.defaultWeight().fillMaxHeight()) {
            if (display.stale) {
                Text("확인 지연 · ${display.checkedAt?.let { time(it) } ?: "-"} 정보", style = style(WColors.Body, 11), maxLines = 1)
            } else if (card.isSearchingNow(model.now)) {
                NowTag()
            }
            Text("${card.maskedName} · ${card.ageLabel}", style = style(WColors.Text, 15, bold = true), maxLines = 1)
            Text(card.dressSummary, style = style(WColors.Body, 13), maxLines = 2)
            Text(
                listOfNotNull(card.heightCm?.let { "${it}cm" }, card.geo.areaLabel).joinToString(" · "),
                style = style(WColors.Muted, 12),
                maxLines = 1,
            )
            Spacer(GlanceModifier.defaultWeight())
            Row(verticalAlignment = Alignment.CenterVertically) {
                Pill("봤어요 182", deepLink(context, "seen/${card.id}"), GlanceModifier.defaultWeight())
                if (display.cards.size > 1) {
                    Spacer(GlanceModifier.width(8.dp))
                    Box(
                        modifier = GlanceModifier.size(width = 44.dp, height = 32.dp).background(WColors.PhotoBg)
                            .cornerRadius(16.dp).clickable(actionRunCallback<NextCardAction>()),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("다음", style = style(WColors.Text, 12, bold = true))
                    }
                }
            }
        }
    }
}

/** 4x4: 최대 3명 카드 목록 */
@Composable
private fun ListLayout(model: WidgetModel, display: WidgetDisplay.Cards) {
    val context = LocalContext.current
    Column(GlanceModifier.fillMaxSize().padding(16.dp)) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("근처 실종자 ${display.cards.size}명", style = style(WColors.Text, 14, bold = true), modifier = GlanceModifier.defaultWeight())
            Text(
                if (display.stale) "확인 지연" else display.checkedAt?.let { time(it) } ?: "",
                style = style(WColors.Muted, 11),
            )
        }
        Spacer(GlanceModifier.height(8.dp))
        display.cards.take(3).forEach { card ->
            Spacer(GlanceModifier.fillMaxWidth().height(1.dp).background(WColors.Line))
            Row(
                modifier = GlanceModifier.fillMaxWidth().padding(vertical = 8.dp).clickable(deepLink(context, "case/${card.id}")),
            ) {
                Photo(model, card, medium = false, modifier = GlanceModifier.size(width = 56.dp, height = 70.dp))
                Spacer(GlanceModifier.width(12.dp))
                Column(GlanceModifier.defaultWeight()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${card.maskedName} · ${card.ageLabel}", style = style(WColors.Text, 14, bold = true))
                        if (card.isSearchingNow(model.now)) {
                            Spacer(GlanceModifier.width(6.dp))
                            NowTag()
                        }
                    }
                    Text(card.dressSummary, style = style(WColors.Body, 12), maxLines = 1)
                    Text("${card.geo.areaLabel} · ${date(card.occurredOn)}", style = style(WColors.Muted, 11), maxLines = 1)
                }
            }
        }
        Spacer(GlanceModifier.defaultWeight())
        Text("자료 출처: 경찰청", style = style(WColors.Muted, 11))
    }
}
