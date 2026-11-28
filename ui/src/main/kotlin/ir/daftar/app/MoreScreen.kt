package ir.daftar.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ir.daftar.app.ui.EmptyHint
import ir.daftar.app.ui.LabeledValue
import ir.daftar.app.ui.MoneyText
import ir.daftar.app.ui.Pill
import ir.daftar.app.ui.SectionCard
import ir.daftar.app.ui.SettingSwitch
import ir.daftar.core.model.CurrencyUnit
import ir.daftar.core.model.JalaliDate
import ir.daftar.core.model.Zones

@Composable
fun MoreScreen(vm: AppViewModel, state: UiState, onOpenReview: () -> Unit) {
    var pendingExport by remember { mutableStateOf(false) }
    var pendingCsv by remember { mutableStateOf(false) }
    var showPinDialog by remember { mutableStateOf(false) }
    var showPasswordDialog by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf<CharArray?>(null) }
    var confirmWipe by remember { mutableStateOf(false) }
    var showAddCategory by remember { mutableStateOf(false) }

    val createJson = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        val pwd = password
        if (uri != null && pwd != null) vm.exportBackup(uri, pwd)
        password = null
        pendingExport = false
    }

    val createCsv = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri ->
        if (uri != null) vm.exportCsv(uri)
        pendingCsv = false
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { Text("بیشتر", style = MaterialTheme.typography.headlineMedium) }

        item {
            SectionCard(title = "منابع پیامک", trailing = { Pill("صندوق بررسی (${state.review.size})", false) { onOpenReview() } }) {
                if (state.sources.isEmpty()) {
                    EmptyHint("هنوز پیامکی خوانده نشده. از «خواندن تاریخچه» شروع کن.")
                }
                state.sources.take(8).forEach { source ->
                    SettingSwitch(
                        title = source.label ?: source.address,
                        subtitle = "${source.messageCount} پیامک" + (source.suggestedType?.label?.let { " · $it" } ?: ""),
                        checked = source.enabled,
                        onChange = { vm.setSenderEnabled(source.address, it) },
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { vm.importHistory() }) { Text("خواندن تاریخچه") }
                    OutlinedButton(onClick = onOpenReview) { Text("بررسی") }
                }
            }
        }

        item {
            SectionCard(title = "نمایش") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("ریال", state.prefs.currency == CurrencyUnit.RIAL) { vm.setCurrency(CurrencyUnit.RIAL) }
                    Pill("تومان", state.prefs.currency == CurrencyUnit.TOMAN) { vm.setCurrency(CurrencyUnit.TOMAN) }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("تم روشن", state.prefs.darkTheme == "light") { vm.setTheme("light") }
                    Pill("تم تاریک", state.prefs.darkTheme == "dark") { vm.setTheme("dark") }
                    Pill("سیستم", state.prefs.darkTheme == "system") { vm.setTheme("system") }
                }
                SettingSwitch("ارقام فارسی", "۱۲۳ به‌جای 123", state.prefs.persianDigits) { vm.setPersianDigits(it) }
                SettingSwitch("پنهان کردن مبلغ‌ها", "برای وقتی کسی از روی شانه نگاه می‌کند", state.prefs.hideAmounts) { vm.setHideAmounts(it) }
                SettingSwitch("حالت پیشرفته", "دسته‌بندی ساده‌تر، جزئیات بیشتر", state.prefs.advancedMode) { vm.setAdvanced(it) }
                LabeledValue("تقویم", if (state.prefs.calendar == "jalali") "شمسی" else state.prefs.calendar)
            }
        }

        item {
            SectionCard(title = "اعلان و یادآوری") {
                LabeledValue("سکوت شبانه", if (state.prefs.quietHoursEnabled) "فعال (۲۳ تا ۷)" else "خاموش")
                SettingSwitch("ساعات سکوت", "اعلان‌ها شب نمی‌آیند", state.prefs.quietHoursEnabled) { vm.setQuietHours(it) }
                SettingSwitch("تشخیص خودکار فرستنده", "پیامک بانک‌های جدید خودکار شناسایی شود", state.prefs.autoSenderDetection) {
                    vm.setAutoDetection(it)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("نگه‌داشتن متن پیامک", state.prefs.rawSmsRetentionDays == 0) { vm.setRetention(0) }
                    Pill("پاک کردن بعد ۳۰ روز", state.prefs.rawSmsRetentionDays == 30) { vm.setRetention(30) }
                    Pill("۷ روز", state.prefs.rawSmsRetentionDays == 7) { vm.setRetention(7) }
                }
                Spacer(Modifier.height(6.dp))
                TextButton(onClick = { vm.rescheduleReminders() }) { Text("بازتنظیم یادآورها") }
            }
        }

        item {
            SectionCard(title = "هوش مصنوعی (اختیاری)") {
                Text(
                    "پیش‌فرض هیچ مدلی استفاده نمی‌شود و هیچ داده‌ای از گوشی خارج نمی‌شود. استخراج با قالب‌ها و قواعد انجام می‌شود.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                SettingSwitch("مدل روی گوشی", "اگر نصب کرده‌ای، فقط وقتی قاعده مطمئن نیست", state.prefs.onDeviceModelEnabled) {
                    vm.setOnDeviceModel(it)
                }
                SettingSwitch("ابر (فقط با اجازه صریح)", "متن قبل از ارسال ماسک می‌شود؛ شماره حساب و شناسه حذف می‌شوند", state.prefs.cloudAiEnabled) {
                    vm.setCloudAi(it)
                }
                if (state.prefs.cloudAiEnabled) {
                    LabeledValue(
                        "اجازه ابر",
                        state.prefs.cloudAiConsentAt?.let { JalaliDate.of(it, Zones.IRAN).format(state.prefs.persianDigits) } ?: "—",
                    )
                }
            }
        }

        item {
            SectionCard(title = "قفل و امنیت") {
                SettingSwitch("قفل برنامه", "با رمز عددی", state.prefs.appLockEnabled) { enabled ->
                    if (enabled) showPinDialog = true else vm.disableAppLock()
                }
                SettingSwitch("اثر انگشت", "باز کردن با اثر انگشت یا چهره", state.prefs.biometricEnabled) { vm.setBiometric(it) }
                LabeledValue("رمزنگاری پایگاه داده", "SQLCipher + کلید Keystore")
            }
        }

        item {
            SectionCard(title = "قالب‌ها") {
                if (state.templates.isEmpty()) {
                    EmptyHint("قالب بانکی آماده‌ای وجود ندارد.")
                }
                state.templates.take(6).forEach { template ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(template.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${template.messageType.label} · ${if (template.origin == ir.daftar.core.model.TemplateOrigin.USER_LEARNED) "یادگرفته" else "پیش‌فرض"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text("${template.hitCount} بار", style = MaterialTheme.typography.bodySmall)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "قالب دلخواه را از روی یک پیامک در صندوق بررسی بساز («یاد گرفتن قالب»).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SectionCard(title = "دسته‌ها") {
                if (state.categories.isEmpty()) {
                    EmptyHint("هنوز دسته‌ای نداری.")
                }
                state.categories.take(12).forEach { category ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(category.title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Text(category.kind.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (category.id.startsWith("cat-user-")) {
                            ir.daftar.app.ui.DeleteIconButton { vm.archiveCategory(category.id) }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Button(onClick = { showAddCategory = true }, modifier = Modifier.fillMaxWidth()) { Text("دسته جدید") }
            }

            SectionCard(title = "حساب‌ها") {
                if (state.accounts.isEmpty()) {
                    EmptyHint("حسابی ثبت نشده.")
                }
                state.accounts.forEach { account ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(account.title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        MoneyText(account.openingBalanceRial, state.prefs, style = MaterialTheme.typography.bodySmall)
                        if (account.id != "acc-cash") {
                            ir.daftar.app.ui.DeleteIconButton { vm.deleteAccount(account.id) }
                        }
                    }
                }
            }
        }

        item {
            SectionCard(title = "پشتیبان") {
                Text(
                    "پشتیبان به‌صورت JSON رمزنگاری‌شده (AES-GCM با کلید مشتق‌شده از رمز خودت) ذخیره می‌شود.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { showPasswordDialog = true }) { Text("پشتیبان رمزنگاری‌شده") }
                    OutlinedButton(onClick = {
                        pendingCsv = true
                        createCsv.launch("daftar-${JalaliDate.today().format(false)}.csv")
                    }) { Text("CSV") }
                }
                state.prefs.lastBackupAt?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "آخرین پشتیبان: ${JalaliDate.of(it, Zones.IRAN).formatLong(state.prefs.persianDigits)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item {
            SectionCard(title = "درباره") {
                LabeledValue("نسخه", "۱.۰.۰")
                LabeledValue("حریم خصوصی", "۱۰۰٪ آفلاین — بدون سرور")
                Text(
                    "دفتر فقط پیامک‌هایی را می‌خواند که خودت اجازه داده‌ای. رمز یک‌بارمصرف (OTP) هرگز ذخیره یا نمایش داده نمی‌شود و لینک پیامک‌ها خودکار باز نمی‌شود.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item {
            SectionCard(title = "منطقه خطر") {
                if (!confirmWipe) {
                    OutlinedButton(onClick = { confirmWipe = true }) { Text("پاک کردن همه داده‌ها") }
                } else {
                    Text(
                        "همه تراکنش‌ها، حساب‌ها و برنامه‌ها پاک می‌شوند. این کار برگشت‌پذیر نیست.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            vm.deleteEverything()
                            confirmWipe = false
                        }) { Text("بله، پاک کن") }
                        OutlinedButton(onClick = { confirmWipe = false }) { Text("انصراف") }
                    }
                }
            }
        }
    }

    if (showAddCategory) {
        AddCategorySheet(vm = vm, state = state, onDismiss = { showAddCategory = false })
    }

    if (showPasswordDialog) {
        ExportPasswordDialog(
            title = "رمز فایل پشتیبان",
            onDismiss = { showPasswordDialog = false },
            onConfirm = { pwd ->
                password = pwd
                showPasswordDialog = false
                pendingExport = true
                createJson.launch("daftar-backup-${JalaliDate.today().format(false)}.json")
            },
        )
    }

    if (showPinDialog) {
        SetPinDialog(
            onDismiss = { showPinDialog = false },
            onSave = { pin ->
                vm.enableAppLock(pin)
                showPinDialog = false
            },
        )
    }
}
