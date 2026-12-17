package app.missingwidget.feature.cases

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.missingwidget.core.ui.CasePhoto
import app.missingwidget.core.ui.MwColors
import app.missingwidget.core.ui.MwScreen
import app.missingwidget.core.ui.PrimaryButton
import app.missingwidget.core.ui.QuietButton
import app.missingwidget.core.ui.SurfaceCard
import app.missingwidget.core.ui.formatMissingDate
import app.missingwidget.core.ui.knownDress

/**
 * 시안 "5. 봤어요". 전화를 대신 걸지 않고 다이얼러에 182만 넣는다.
 * 누가 눌렀는지, 언제 눌렀는지 기록하지 않는다.
 */
@Composable
fun SeenScreen(
    onBack: () -> Unit,
    viewModel: CaseViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val card = state.card
    LaunchedEffect(state.loading, card) { if (!state.loading && card == null) onBack() }
    if (card == null) return
    // 옷차림이 없는 사람이면 "옷차림 정보 없음 차림이었고"가 되지 않게 비워 둔다.
    val firstDress = card.knownDress?.split(',', '·', '/')?.map { it.trim() }?.firstOrNull { it.isNotEmpty() }

    MwScreen(
        title = null,
        onBack = onBack,
        bottom = {
            PrimaryButton(
                "182 전화 열기",
                onClick = {
                    try {
                        context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:182")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (_: ActivityNotFoundException) {
                        // 전화 앱이 없는 태블릿 등. 번호는 화면에 이미 보인다.
                    }
                },
            )
            Text(
                "전화 앱에 182가 입력돼요. 통화는 직접 눌러 주세요.",
                style = MaterialTheme.typography.labelSmall,
                color = MwColors.Subtle,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
            QuietButton("잘못 눌렀어요", onClick = onBack)
            Text(
                "누가 눌렀는지는 기록하지 않아요",
                style = MaterialTheme.typography.labelSmall,
                color = MwColors.Subtle,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        },
    ) {
        Spacer(Modifier.height(8.dp))
        Text("182에 이렇게\n말해 주세요", style = MaterialTheme.typography.headlineSmall, color = MwColors.Ink)
        Spacer(Modifier.height(16.dp))
        SurfaceCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CasePhoto(state.photo, Modifier.size(width = 64.dp, height = 80.dp))
                Spacer(Modifier.width(14.dp))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("${card.maskedName} (${card.ageLabel})", style = MaterialTheme.typography.titleMedium, color = MwColors.Ink)
                    Text(listOfNotNull(firstDress, card.geo.areaLabel).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MwColors.Ink2)
                    Text("${formatMissingDate(card.occurredOn)} 실종", style = MaterialTheme.typography.labelSmall, color = MwColors.Subtle)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            "\"실종 신고된 ${card.maskedName} 님을 본 것 같아요." +
                (firstDress?.let { " $it 차림이었고," } ?: "") +
                " 지금 ○○ 근처예요.\"",
            style = MaterialTheme.typography.bodyMedium,
            color = MwColors.ScriptText,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(MwColors.ScriptBg)
                .padding(16.dp),
        )
        Spacer(Modifier.height(16.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Tip("본 장소와 시각을 함께 알려 주세요.")
            Tip("무리하게 붙잡지 말고, 가능하면 시선을 떼지 마세요.")
            Tip("확실하지 않아도 괜찮아요. 판단은 경찰이 합니다.")
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun Tip(text: String) {
    Row {
        Text("·", style = MaterialTheme.typography.bodyMedium, color = MwColors.Muted, modifier = Modifier.width(14.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MwColors.Ink2)
    }
}
