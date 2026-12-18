package app.missingwidget.feature.onboarding

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import app.missingwidget.core.ui.MwColors
import app.missingwidget.core.ui.MwScreen
import app.missingwidget.core.ui.PrimaryButton
import app.missingwidget.core.ui.QuietButton

private enum class Step { Notice, AskBackground }

/**
 * 시안 "2. 위치 안내". Google Play의 "눈에 띄는 공개" 요건에 맞춰
 * 권한 요청 전에 백그라운드 위치를 쓰는 이유를 먼저 보여 준다.
 * 순서: 대략 위치 허용 → (Android 10 이상) 설정 화면에서 "항상 허용".
 */
@Composable
fun LocationNoticeScreen(
    onBack: (() -> Unit)?,
    onDone: () -> Unit,
    onChooseSavedPlaces: () -> Unit,
    viewModel: OnboardingViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    var terms by rememberSaveable { mutableStateOf(false) }
    var personal by rememberSaveable { mutableStateOf(false) }
    var step by rememberSaveable { mutableStateOf(Step.Notice) }
    var reading by rememberSaveable { mutableStateOf<Terms?>(null) }

    val backgroundLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        // "항상 허용"을 고르지 않아도 앱이 열려 있을 때는 동작한다. 위젯 갱신만 늦어진다.
        viewModel.finishWithLocation(onDone)
    }
    val coarseLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        when {
            !granted -> step = Step.Notice
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !viewModel.hasBackground() -> step = Step.AskBackground
            else -> viewModel.finishWithLocation(onDone)
        }
    }

    if (step == Step.AskBackground) {
        BackgroundStep(
            onAllow = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    backgroundLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                }
            },
            onSkip = { viewModel.finishWithLocation(onDone) },
            onOpenSettings = {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            },
        )
        return
    }

    MwScreen(
        title = null,
        onBack = onBack,
        bottom = {
            ConsentRow("[필수] 위치기반서비스 이용약관", terms, { terms = it }, onRead = { reading = Terms.Location })
            ConsentRow("[필수] 개인위치정보 수집·이용 동의", personal, { personal = it }, onRead = { reading = Terms.Personal })
            Spacer(Modifier.height(10.dp))
            PrimaryButton(
                "동의하고 위치 허용하기",
                enabled = terms && personal,
                onClick = {
                    if (viewModel.hasCoarse()) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !viewModel.hasBackground()) step = Step.AskBackground
                        else viewModel.finishWithLocation(onDone)
                    } else {
                        coarseLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                    }
                },
            )
            QuietButton("위치 대신 동네를 직접 정할게요", onClick = { viewModel.finishWithSavedPlaces(onChooseSavedPlaces) })
        },
    ) {
        Spacer(Modifier.height(16.dp))
        Text("위치를 이렇게 씁니다", style = MaterialTheme.typography.headlineSmall, color = MwColors.Ink)
        Spacer(Modifier.height(12.dp))
        Text(
            buildAnnotatedString {
                append("이 앱은 ")
                withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = MwColors.Ink)) { append("앱을 닫았을 때도 위치를 사용") }
                append("해 근처 실종자를 홈 위젯과 잠금화면에 보여 줍니다.")
            },
            style = MaterialTheme.typography.bodyLarge,
            color = MwColors.Muted,
        )
        Spacer(Modifier.height(20.dp))
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Numbered(1, "대략 위치만 받아요", "약 1km 단위예요. 정확한 위치는 요청하지 않아요.")
            Numbered(2, "1km 넘게 움직일 때만 확인해요", "마지막 위치 하나만 기기에 두고, 이동 기록은 남기지 않아요.")
            if (viewModel.locationStaysOnDevice) {
                Numbered(3, "위치는 폰 밖으로 보내지 않아요", "근처 계산은 폰 안에서 해요.")
            } else {
                Numbered(3, "서버는 위치를 저장하지 않아요", "근처 계산이 끝나면 바로 버려요.")
            }
        }
        Spacer(Modifier.height(18.dp))
        Text(
            buildAnnotatedString {
                append("다음 화면에서 위치를 허용한 뒤, 설정 화면에서 ")
                withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = MwColors.Ink)) { append("'항상 허용'") }
                append("을 골라 주세요.")
            },
            style = MaterialTheme.typography.bodySmall,
            color = MwColors.Muted,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(MwColors.AccentSoft)
                .padding(14.dp),
        )
        Spacer(Modifier.height(16.dp))
    }

    reading?.let { t -> TermsDialog(t.title, t.body(viewModel.locationStaysOnDevice), onDismiss = { reading = null }) }
}

@Composable
private fun BackgroundStep(onAllow: () -> Unit, onSkip: () -> Unit, onOpenSettings: () -> Unit) {
    MwScreen(
        title = null,
        onBack = null,
        bottom = {
            PrimaryButton("'항상 허용' 고르러 가기", onClick = onAllow)
            QuietButton("설정 화면 직접 열기", onClick = onOpenSettings)
            QuietButton("나중에 할게요", onClick = onSkip)
        },
    ) {
        Spacer(Modifier.height(16.dp))
        Text("마지막으로 '항상 허용'", style = MaterialTheme.typography.headlineSmall, color = MwColors.Ink)
        Spacer(Modifier.height(12.dp))
        Text(
            "위젯과 잠금화면은 앱을 열지 않을 때 바뀝니다. 그래서 위치 권한을 '항상 허용'으로 바꿔야 움직인 동네에 맞춰 바뀌어요.\n\n" +
                "다음 화면의 위치 권한에서 '항상 허용'을 골라 주세요. 고르지 않으면 앱을 열 때만 위치가 맞춰집니다.",
            style = MaterialTheme.typography.bodyLarge,
            color = MwColors.Muted,
        )
    }
}

@Composable
private fun Numbered(n: Int, title: String, body: String) {
    Row {
        Box(
            Modifier.size(26.dp).clip(CircleShape).background(MwColors.AccentSoft),
            contentAlignment = Alignment.Center,
        ) {
            Text("$n", style = MaterialTheme.typography.labelMedium, color = MwColors.AccentOnSoft)
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MwColors.Ink)
            Text(body, style = MaterialTheme.typography.bodySmall, color = MwColors.Muted)
        }
    }
}

@Composable
private fun ConsentRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit, onRead: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .weight(1f)
                .toggleable(value = checked, role = Role.Checkbox, onValueChange = onChange)
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = checked, onCheckedChange = null)
            Spacer(Modifier.width(8.dp))
            Text(label, style = MaterialTheme.typography.bodySmall, color = MwColors.Ink)
        }
        TextButton(onClick = onRead) { Text("보기", style = MaterialTheme.typography.labelSmall, color = MwColors.Muted) }
    }
}

private enum class Terms(val title: String, private val serverBody: String, private val onDeviceBody: String = serverBody) {
    // 법률 검토 전 초안. 출시 전에 위치정보사업자 신고 내용과 맞춰 확정해야 한다.
    Location(
        "위치기반서비스 이용약관 (초안)",
        "1. 이 앱은 기기의 대략 위치(약 1km 단위)를 받아 주변 실종 신고를 보여 주는 위치기반서비스를 제공합니다.\n" +
            "2. 위치는 근처 실종 신고를 고르는 데에만 쓰고, 다른 목적으로 쓰지 않습니다.\n" +
            "3. 이용자는 언제든 설정에서 동의를 철회할 수 있고, 철회하면 기기에 남은 위치 값을 지웁니다.\n" +
            "4. 위치정보 이용·제공사실 확인자료는 관련 법령에 따라 보관합니다.\n" +
            "5. 만 14세 미만은 이용할 수 없습니다.",
    ),
    Personal(
        "개인위치정보 수집·이용 동의 (초안)",
        "수집 항목: 기기의 대략 위치(소수점 둘째 자리로 자른 좌표)\n" +
            "이용 목적: 내 근처 실종 신고를 골라 홈 위젯과 잠금화면에 보여 주기\n" +
            "보관: 기기에는 마지막 위치 하나만 암호화해 두고, 서버는 근처 계산 직후 버립니다.\n" +
            "거부할 권리: 동의하지 않아도 동네를 직접 정해 쓸 수 있습니다.",
        "수집 항목: 기기의 대략 위치(소수점 둘째 자리로 자른 좌표)\n" +
            "이용 목적: 내 근처 실종 신고를 골라 홈 위젯과 잠금화면에 보여 주기\n" +
            "보관: 기기에는 마지막 위치 하나만 암호화해 둡니다. 근처 계산은 기기 안에서 하고, 위치를 기기 밖으로 보내지 않습니다.\n" +
            "거부할 권리: 동의하지 않아도 동네를 직접 정해 쓸 수 있습니다.",
    ),
    ;

    fun body(locationStaysOnDevice: Boolean) = if (locationStaysOnDevice) onDeviceBody else serverBody
}

@Composable
private fun TermsDialog(title: String, body: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("닫기") } },
        title = { Text(title, style = MaterialTheme.typography.titleMedium) },
        text = {
            Text(
                body,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.verticalScroll(rememberScrollState()),
            )
        },
    )
}
