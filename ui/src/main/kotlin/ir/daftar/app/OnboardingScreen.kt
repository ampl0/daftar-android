package ir.daftar.app

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import ir.daftar.app.ui.Pill
import ir.daftar.app.ui.SectionCard
import ir.daftar.app.ui.SettingSwitch
import ir.daftar.core.model.AccountKind
import ir.daftar.data.db.DbPassphrase
import ir.daftar.ingest.SmsHistoryReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun OnboardingScreen(vm: AppViewModel, state: UiState) {
    val context = LocalContext.current
    var step by remember { mutableStateOf(0) }
    var smsGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED,
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        smsGranted = result[Manifest.permission.READ_SMS] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        StepDots(active = step, count = 4)
        Spacer(Modifier.height(20.dp))

        when (step) {
            0 -> {
                Text("دفتر", style = MaterialTheme.typography.displaySmall)
                Spacer(Modifier.height(8.dp))
                Text(
                    "هزینه‌هایت را از پیامک‌های بانکی خودکار ثبت می‌کند و می‌پرسد «برای چی بود؟»",
                    style = MaterialTheme.typography.bodyLarge,
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    "همه‌چیز روی همین گوشی می‌ماند. هیچ داده‌ای بدون اجازه صریح تو به شبکه نمی‌رود.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(22.dp))
                Button(onClick = { step = 1 }, modifier = Modifier.fillMaxWidth()) { Text("شروع") }
            }

            1 -> {
                Text("اجازه خواندن پیامک", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(8.dp))
                Text(
                    "برای ثبت خودکار تراکنش‌ها به اجازه پیامک نیاز است. فقط پیامک فرستنده‌هایی که خودت انتخاب می‌کنی پردازش می‌شود.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "رمز یک‌بارمصرف (OTP) هرگز ذخیره یا نمایش داده نمی‌شود، پیام تبلیغاتی نادیده گرفته می‌شود و لینک‌ها باز نمی‌شوند.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(18.dp))
                if (smsGranted) {
                    Text("اجازه داده شد ✓", color = MaterialTheme.colorScheme.primary)
                } else {
                    Button(
                        onClick = {
                            permissionLauncher.launch(
                                arrayOf(
                                    Manifest.permission.READ_SMS,
                                    Manifest.permission.RECEIVE_SMS,
                                    Manifest.permission.POST_NOTIFICATIONS,
                                )
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("اجازه بده") }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { step = 0 }) { Text("قبلی") }
                    Button(onClick = { step = 2 }, modifier = Modifier.weight(1f)) { Text("بعدی") }
                }
            }

            2 -> {
                Text("حساب‌هایت", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "حداقل یک حساب بساز تا تراکنش‌ها به آن وصل شوند. حساب نقدی از قبل ساخته شده است.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                var title by remember { mutableStateOf("") }
                var digits by remember { mutableStateOf("") }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("نام حساب (مثلاً بانک ملی)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = digits,
                    onValueChange = { digits = it.filter { ch -> ch.isDigit() }.take(4) },
                    label = { Text("۴ رقم آخر کارت (اختیاری)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        if (title.isNotBlank()) {
                            vm.addAccount(title, digits, AccountKind.BANK)
                            title = ""
                            digits = ""
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("افزودن حساب") }
                Spacer(Modifier.height(10.dp))
                state.accounts.take(4).forEach { account ->
                    Text("• ${account.title}", style = MaterialTheme.typography.bodyMedium)
                }
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { step = 1 }) { Text("قبلی") }
                    Button(onClick = { step = 3 }, modifier = Modifier.weight(1f)) { Text("بعدی") }
                }
            }

            else -> {
                Text("پیامک‌ها را انتخاب کن", style = MaterialTheme.typography.headlineSmall)
                Text(
                    if (smsGranted) "فرستنده‌های پیدا شده را روشن کن. بقیه نادیده گرفته می‌شوند."
                    else "بدون اجازه پیامک، می‌توانی همه‌چیز را دستی ثبت کنی.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))

                val senders by produceState(emptyList<SmsHistoryReader.SenderSummary>(), smsGranted) {
                    value = if (smsGranted) {
                        withContext(Dispatchers.IO) { runCatching { vm.readSenders() }.getOrDefault(emptyList()) }
                    } else {
                        emptyList()
                    }
                }

                LazyColumn(modifier = Modifier.height(260.dp)) {
                    items(senders.take(12)) { sender ->
                        SettingSwitch(
                            title = sender.address,
                            subtitle = "${sender.count} پیامک" + (sender.suggestedType?.label?.let { " · پیشنهاد: $it" } ?: ""),
                            checked = state.sources.firstOrNull { it.address == sender.address }?.enabled == true,
                            onChange = { vm.setSenderEnabled(sender.address, it) },
                        )
                    }
                    if (senders.isEmpty() && smsGranted) {
                        item { Text("فرستنده‌ای پیدا نشد. بعداً از «بیشتر» اضافه کن.", style = MaterialTheme.typography.bodySmall) }
                    }
                }

                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { step = 2 }) { Text("قبلی") }
                    Button(
                        onClick = {
                            if (smsGranted) vm.importHistory(1500)
                            vm.completeOnboarding()
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("شروع استفاده") }
                }
                Spacer(Modifier.height(6.dp))
                TextButton(onClick = { vm.completeOnboarding() }) { Text("رد کردن") }
            }
        }
    }
}

@Composable
private fun StepDots(active: Int, count: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(count) { index ->
            androidx.compose.foundation.layout.Box(
                Modifier
                    .size(if (index == active) 10.dp else 7.dp)
                    .background(
                        if (index == active) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                        CircleShape,
                    ),
            )
        }
    }
}
