package app.missingwidget.feature.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.missingwidget.core.ui.MwColors
import app.missingwidget.core.ui.MwScreen
import app.missingwidget.core.ui.PersonSilhouette
import app.missingwidget.core.ui.PrimaryButton
import app.missingwidget.core.ui.SourceFooter

/** 시안 "1. 시작". 만 14세 미만은 쓸 수 없다(개인위치정보 법정대리인 동의를 받지 않는 대신). */
@Composable
fun WelcomeScreen(onStart: () -> Unit) {
    var ageOk by rememberSaveable { mutableStateOf(false) }
    MwScreen(
        title = null,
        onBack = null,
        bottom = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .toggleable(value = ageOk, role = Role.Checkbox, onValueChange = { ageOk = it })
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = ageOk, onCheckedChange = null)
                Spacer(Modifier.width(8.dp))
                Text("만 14세 이상입니다", style = MaterialTheme.typography.bodyMedium, color = MwColors.Ink)
            }
            Spacer(Modifier.height(8.dp))
            PrimaryButton("시작하기", onClick = onStart, enabled = ageOk)
            Spacer(Modifier.height(12.dp))
            SourceFooter("자료 출처: 경찰청 안전Dream")
        },
    ) {
        Spacer(Modifier.height(24.dp))
        Text("실종자 위젯", style = MaterialTheme.typography.labelMedium, color = MwColors.Muted)
        Spacer(Modifier.height(16.dp))
        SampleWidget()
        Spacer(Modifier.height(6.dp))
        Text(
            "홈 위젯 예시 (가상의 인물)",
            style = MaterialTheme.typography.labelSmall,
            color = MwColors.Subtle,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
        Spacer(Modifier.height(28.dp))
        Text("자주 보는 화면에\n근처 실종자를 조용히", style = MaterialTheme.typography.headlineMedium, color = MwColors.Ink)
        Spacer(Modifier.height(12.dp))
        Text(
            "알림 대신 홈 위젯과 잠금화면에 내 근처 실종자의 사진과 옷차림을 띄워 둡니다. 찾고 나면 바로 사라집니다.",
            style = MaterialTheme.typography.bodyLarge,
            color = MwColors.Muted,
        )
        Spacer(Modifier.height(20.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Bullet("소리와 진동 없이 화면에만")
            Bullet("내 근처 5km 안의 실종 신고만")
            Bullet("\"봤어요\"를 누르면 182로 바로 연결")
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Bullet(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.size(6.dp).clip(CircleShape).background(MwColors.Accent))
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MwColors.Ink2)
    }
}

/** 위젯이 어떻게 보이는지 보여 주는 가상 예시(4×2). 실제 사람이 아니다. */
@Composable
private fun SampleWidget() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(160.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(MwColors.Dark),
    ) {
        PersonSilhouette(
            modifier = Modifier.align(Alignment.CenterEnd).fillMaxWidth(0.5f).fillMaxHeight(),
            background = MwColors.DarkPhotoBg,
            figure = MwColors.DarkPhotoFigure,
        )
        Box(
            Modifier
                .matchParentSize()
                .background(
                    Brush.horizontalGradient(
                        0f to MwColors.Dark,
                        0.5f to MwColors.Dark.copy(alpha = 0.9f),
                        0.75f to MwColors.Dark.copy(alpha = 0f),
                    ),
                ),
        )
        Column(
            modifier = Modifier.fillMaxWidth(0.66f).fillMaxHeight().padding(start = 16.dp, top = 14.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                "지금 찾는 중 · 2일째",
                style = MaterialTheme.typography.labelSmall,
                color = MwColors.DarkNowText,
                modifier = Modifier.background(MwColors.DarkNowBg, RoundedCornerShape(50)).padding(horizontal = 9.dp, vertical = 1.dp),
            )
            Spacer(Modifier.weight(1f))
            Text("김○○ 8세", style = MaterialTheme.typography.headlineSmall, color = MwColors.Surface)
            Text("노란 우비, 남색 바지", style = MaterialTheme.typography.bodySmall, color = MwColors.DarkText, maxLines = 1)
            Text("망원동 부근 · 12월 16일", style = MaterialTheme.typography.labelSmall, color = MwColors.DarkMuted)
        }
    }
}
