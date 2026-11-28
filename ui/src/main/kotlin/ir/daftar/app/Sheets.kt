package ir.daftar.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import ir.daftar.app.ui.MoneyText
import ir.daftar.app.ui.Pill
import ir.daftar.core.model.BillType
import ir.daftar.core.model.CreditType
import ir.daftar.core.model.JalaliDate
import ir.daftar.core.model.Money
import ir.daftar.core.model.ObligationKind
import ir.daftar.core.model.Transaction
import ir.daftar.core.model.TxDirection

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReasonSheet(
    vm: AppViewModel,
    state: UiState,
    transaction: Transaction,
    onDismiss: () -> Unit,
) {
    val suggestions = remember(transaction.id, state.learned, state.categories) {
        runCatching { suggestionsFor(transaction, state) }.getOrDefault(emptyList())
    }
    var text by remember { mutableStateOf(transaction.reason ?: "") }
    var categoryId by remember { mutableStateOf(transaction.categoryId) }
    var learn by remember { mutableStateOf(true) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
        ) {
            Text(
                Money.format(transaction.amountRial, state.prefs.currency, state.prefs.persianDigits) + " برداشت شد",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text("برای چی بود؟", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(12.dp))

            if (suggestions.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(suggestions) { chip ->
                        Pill(text = chip.label, selected = text == chip.reason) {
                            text = chip.reason
                            categoryId = chip.categoryId
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }

            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("علت تراکنش") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = MaterialTheme.shapes.small,
            )
            Spacer(Modifier.height(10.dp))
            Text("دسته", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { Pill("بی‌دسته", categoryId == null) { categoryId = null } }
                items(state.categories.filter { it.kind == ir.daftar.core.model.CategoryKind.EXPENSE }) { category ->
                    Pill(category.title, categoryId == category.id) { categoryId = category.id }
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("یاد بگیر", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "دفعه بعد خودش همین علت را می‌گذارد",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = learn, onCheckedChange = { learn = it })
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = {
                        vm.confirmReason(transaction.id, text.ifBlank { "بدون علت" }, categoryId, learn)
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f),
                ) { Text("ثبت") }
                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("بستن") }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddTransactionSheet(
    vm: AppViewModel,
    state: UiState,
    prefillAmountRial: Long? = null,
    onDismiss: () -> Unit,
) {
    var amountText by remember {
        mutableStateOf(prefillAmountRial?.let { Money.formatPlain(it, state.prefs.currency, false) } ?: "")
    }
    var direction by remember { mutableStateOf(TxDirection.EXPENSE) }
    var reason by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var categoryId by remember { mutableStateOf<String?>(null) }
    var accountId by remember { mutableStateOf(state.accounts.firstOrNull()?.id) }

    val amountRial = Money.parseUserInput(amountText, state.prefs.currency)
    val categories = state.categories.filter {
        if (direction == TxDirection.INCOME) it.kind == ir.daftar.core.model.CategoryKind.INCOME
        else it.kind == ir.daftar.core.model.CategoryKind.EXPENSE
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
        ) {
            Text("ثبت دستی", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = amountText,
                onValueChange = { amountText = it },
                label = { Text("مبلغ (${if (state.prefs.currency == ir.daftar.core.model.CurrencyUnit.TOMAN) "تومان" else "ریال"})") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = MaterialTheme.shapes.small,
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("هزینه", direction == TxDirection.EXPENSE) { direction = TxDirection.EXPENSE }
                Pill("درآمد", direction == TxDirection.INCOME) { direction = TxDirection.INCOME }
            }
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = reason,
                onValueChange = { reason = it },
                label = { Text("علت") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = MaterialTheme.shapes.small,
            )
            Spacer(Modifier.height(10.dp))
            Text("دسته", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { Pill("بی‌دسته", categoryId == null) { categoryId = null } }
                items(categories) { category ->
                    Pill(category.title, categoryId == category.id) { categoryId = category.id }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text("حساب", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.accounts) { account ->
                    Pill(account.title, accountId == account.id) { accountId = account.id }
                }
            }
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text("یادداشت (اختیاری)") },
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.small,
            )
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = {
                    val value = amountRial
                    if (value != null && value > 0) {
                        vm.addTransaction(
                            amountRial = value,
                            direction = direction,
                            accountId = accountId,
                            categoryId = categoryId,
                            reason = reason,
                            note = note.ifBlank { null },
                        )
                    }
                    onDismiss()
                },
                enabled = amountRial != null && amountRial > 0,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (amountRial != null) "ثبت " + Money.format(amountRial, state.prefs.currency, state.prefs.persianDigits) else "مبلغ را وارد کن") }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddBillSheet(vm: AppViewModel, state: UiState, onDismiss: () -> Unit) {
    var type by remember { mutableStateOf(BillType.ELECTRICITY) }
    var amount by remember { mutableStateOf("") }
    var due by remember { mutableStateOf(JalaliDate.today().plusDays(10).format(false)) }
    val rial = Money.parseUserInput(amount, state.prefs.currency)

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(20.dp)) {
            Text("قبض جدید", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(10.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(BillType.entries.toList()) { billType ->
                    Pill(billType.label, type == billType) { type = billType }
                }
            }
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = amount,
                onValueChange = { amount = it },
                label = { Text("مبلغ") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = due,
                onValueChange = { due = it },
                label = { Text("سررسید (۱۴۰۵/۰۹/۱۸)") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = {
                    val value = rial
                    if (value != null && value > 0) {
                        vm.addBill(type, value, JalaliDate.parse(due)?.toLocalDate(), null)
                    }
                    onDismiss()
                },
                enabled = rial != null && rial > 0,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("ذخیره") }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddCreditSheet(vm: AppViewModel, state: UiState, onDismiss: () -> Unit) {
    var title by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(CreditType.BONUS_CHARGE) }
    var amount by remember { mutableStateOf("") }
    var expires by remember { mutableStateOf(JalaliDate.today().plusDays(30).format(false)) }
    val rial = Money.parseUserInput(amount, state.prefs.currency)

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(20.dp)) {
            Text("اعتبار یا بسته", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(10.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(CreditType.entries.toList()) { creditType ->
                    Pill(creditType.label, type == creditType) { type = creditType }
                }
            }
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("عنوان (مثلاً شارژ ایرانسل)") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = amount,
                onValueChange = { amount = it },
                label = { Text("مبلغ") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = expires,
                onValueChange = { expires = it },
                label = { Text("انقضا") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = {
                    val value = rial
                    if (value != null && value > 0) {
                        vm.addCredit(title.ifBlank { type.label }, type, value, JalaliDate.parse(expires)?.toLocalDate())
                    }
                    onDismiss()
                },
                enabled = rial != null && rial > 0,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("ذخیره") }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddObligationSheet(vm: AppViewModel, state: UiState, onDismiss: () -> Unit) {
    var title by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf(ObligationKind.INSTALLMENT) }
    var amount by remember { mutableStateOf("") }
    val rial = Money.parseUserInput(amount, state.prefs.currency)

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(20.dp)) {
            Text("بدهی یا قسط", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(10.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(ObligationKind.entries.toList()) { obligationKind ->
                    Pill(obligationKind.label, kind == obligationKind) { kind = obligationKind }
                }
            }
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("عنوان") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = amount,
                onValueChange = { amount = it },
                label = { Text("کل مبلغ") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = {
                    val value = rial
                    if (value != null && value > 0) vm.addObligation(title.ifBlank { kind.label }, kind, value, null)
                    onDismiss()
                },
                enabled = rial != null && rial > 0,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("ذخیره") }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddRuleSheet(vm: AppViewModel, state: UiState, onDismiss: () -> Unit) {
    var title by remember { mutableStateOf("") }
    var direction by remember { mutableStateOf(TxDirection.INCOME) }
    var amount by remember { mutableStateOf("") }
    var day by remember { mutableStateOf("1") }
    val rial = Money.parseUserInput(amount, state.prefs.currency)

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(20.dp)) {
            Text("درآمد یا پرداخت تکرارشونده", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("درآمد", direction == TxDirection.INCOME) { direction = TxDirection.INCOME }
                Pill("پرداخت", direction == TxDirection.EXPENSE) { direction = TxDirection.EXPENSE }
            }
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("عنوان (مثلاً حقوق)") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = amount,
                    onValueChange = { amount = it },
                    label = { Text("مبلغ") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                )
                OutlinedTextField(
                    value = day,
                    onValueChange = { day = it.filter { ch -> ch.isDigit() }.take(2) },
                    label = { Text("روز ماه") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.width(110.dp),
                    singleLine = true,
                )
            }
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = {
                    if (title.isNotBlank()) {
                        vm.addRule(title, direction, rial, day.toIntOrNull() ?: 1)
                    }
                    onDismiss()
                },
                enabled = title.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("ذخیره") }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
fun SetPinDialog(onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var pin by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    val valid = pin.length >= 4 && pin == repeat
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("رمز قفل برنامه") },
        text = {
            Column {
                Text(
                    "رمز فقط برای ورود به برنامه است؛ کلید رمزنگاری پایگاه داده جدا و در Keystore اندروید نگهداری می‌شود.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = pin,
                    onValueChange = { pin = it.filter { c -> c.isDigit() }.take(8) },
                    label = { Text("رمز (حداقل ۴ رقم)") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = repeat,
                    onValueChange = { repeat = it.filter { c -> c.isDigit() }.take(8) },
                    label = { Text("تکرار رمز") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = { onSave(pin) }, enabled = valid) { Text("ذخیره") }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) { Text("انصراف") }
        },
    )
}

@Composable
fun ExportPasswordDialog(title: String, onDismiss: () -> Unit, onConfirm: (CharArray) -> Unit) {
    var password by remember { mutableStateOf("") }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                Text(
                    "این رمز را جایی امن نگه دار؛ بدون آن فایل پشتیبان قابل بازیابی نیست.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("رمز فایل") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(
                onClick = { onConfirm(password.toCharArray()) },
                enabled = password.length >= 6,
            ) { Text("ادامه") }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) { Text("انصراف") }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddCategorySheet(vm: AppViewModel, state: UiState, onDismiss: () -> Unit) {
    var title by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf(ir.daftar.core.model.CategoryKind.EXPENSE) }
    var budget by remember { mutableStateOf("") }
    val palette = listOf(
        0xFF6B8E7B, 0xFFB5651D, 0xFF8A6BB5, 0xFF3B7A9E, 0xFFB54B6B, 0xFF7B8E3B,
    )
    var color by remember { mutableStateOf(palette.first()) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(20.dp)) {
            Text("دسته جدید", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("نام دسته (مثلاً خرید خانه)") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )
            Spacer(Modifier.height(10.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(ir.daftar.core.model.CategoryKind.entries.toList()) { k ->
                    Pill(k.label, kind == k) { kind = k }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text("رنگ", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                palette.forEach { c ->
                    androidx.compose.material3.Surface(
                        color = androidx.compose.ui.graphics.Color(c),
                        shape = androidx.compose.foundation.shape.CircleShape,
                        border = if (color == c) androidx.compose.foundation.BorderStroke(3.dp, MaterialTheme.colorScheme.onSurface) else null,
                        modifier = Modifier
                            .padding(1.dp)
                            .width(34.dp)
                            .height(34.dp)
                            .clickable { color = c },
                    ) {}
                }
            }
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = budget,
                onValueChange = { budget = it },
                label = { Text("بودجه ماهانه (اختیاری)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = {
                    val budgetToman = Money.parseUserInput(budget, state.prefs.currency)?.let { it / 10 } ?: 0
                    vm.addCategory(title, kind, color, budgetToman)
                    onDismiss()
                },
                enabled = title.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("ساخت دسته") }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LearnTemplateSheet(
    vm: AppViewModel,
    state: UiState,
    sampleText: String,
    defaultIssuer: String?,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(defaultIssuer ?: "") }
    var issuer by remember { mutableStateOf(defaultIssuer ?: "") }
    var messageType by remember { mutableStateOf(ir.daftar.core.model.MessageType.BANK_TX) }
    var amountValue by remember { mutableStateOf("") }
    var accountValue by remember { mutableStateOf("") }
    var balanceValue by remember { mutableStateOf("") }
    var kindValue by remember { mutableStateOf("") }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(20.dp).verticalScroll(rememberScrollState())) {
            Text("یاد گرفتن قالب از این پیامک", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(8.dp))
            Text(
                sampleText.take(400),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("نام قالب") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(value = issuer, onValueChange = { issuer = it }, label = { Text("ناشر (اختیاری)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(ir.daftar.core.model.MessageType.entries.toList()) { t ->
                    Pill(t.label, messageType == t) { messageType = t }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text("مقدار هر فیلد را از متن پیامک کپی کن و اینجا بچسبان:", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(value = amountValue, onValueChange = { amountValue = it }, label = { Text("مبلغ") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(value = balanceValue, onValueChange = { balanceValue = it }, label = { Text("مانده (اختیاری)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(value = accountValue, onValueChange = { accountValue = it }, label = { Text("حساب (اختیاری)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(value = kindValue, onValueChange = { kindValue = it }, label = { Text("نوع/عنوان (اختیاری)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = {
                    val highlights = buildMap {
                        if (amountValue.isNotBlank()) put("amount", amountValue)
                        if (balanceValue.isNotBlank()) put("balance", balanceValue)
                        if (accountValue.isNotBlank()) put("account", accountValue)
                        if (kindValue.isNotBlank()) put("kind", kindValue)
                    }
                    vm.learnTemplate(
                        name = name,
                        issuerLabel = issuer.ifBlank { null },
                        messageType = messageType,
                        sampleText = sampleText,
                        highlights = highlights,
                    )
                    onDismiss()
                },
                enabled = amountValue.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("یاد بگیر") }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditTransactionSheet(
    vm: AppViewModel,
    state: UiState,
    tx: Transaction,
    onDismiss: () -> Unit,
) {
    var amount by remember { mutableStateOf(
        Money.format(tx.amountRial, state.prefs.currency, false).replace(",", "")
    ) }
    var direction by remember { mutableStateOf(tx.direction) }
    var accountId by remember { mutableStateOf(tx.accountId) }
    var categoryId by remember { mutableStateOf(tx.categoryId) }
    var reason by remember { mutableStateOf(tx.reason ?: "") }
    var merchant by remember { mutableStateOf(tx.merchant ?: "") }
    var note by remember { mutableStateOf(tx.note ?: "") }
    val rial = Money.parseUserInput(amount, state.prefs.currency)

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(20.dp).verticalScroll(rememberScrollState())) {
            Text("ویرایش تراکنش", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = amount,
                onValueChange = { amount = it },
                label = { Text("مبلغ") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(
                    listOf(TxDirection.EXPENSE, TxDirection.INCOME, TxDirection.TRANSFER, TxDirection.FEE),
                ) { d ->
                    Pill(
                        when (d) {
                            TxDirection.EXPENSE -> "هزینه"
                            TxDirection.INCOME -> "درآمد"
                            TxDirection.TRANSFER -> "انتقال"
                            TxDirection.FEE -> "کارمزد"
                            else -> d.name
                        },
                        direction == d,
                    ) { direction = d }
                }
            }
            Spacer(Modifier.height(8.dp))
            if (state.accounts.isNotEmpty()) {
                Text("حساب", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(state.accounts) { acc ->
                        Pill(acc.title, accountId == acc.id) { accountId = acc.id }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            if (state.categories.isNotEmpty()) {
                Text("دسته", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(state.categories) { cat ->
                        Pill(cat.title, categoryId == cat.id) { categoryId = cat.id }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            OutlinedTextField(value = reason, onValueChange = { reason = it }, label = { Text("علت") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(value = merchant, onValueChange = { merchant = it }, label = { Text("فروشنده/طرف حساب") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("یادداشت") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = {
                    val value = rial
                    if (value != null && value > 0) {
                        vm.updateTransaction(
                            id = tx.id,
                            amountRial = value,
                            direction = direction,
                            occurredAt = tx.occurredAt,
                            accountId = accountId,
                            categoryId = categoryId,
                            reason = reason,
                            merchant = merchant.ifBlank { null },
                            note = note.ifBlank { null },
                        )
                    }
                    onDismiss()
                },
                enabled = rial != null && rial > 0,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("ذخیره تغییرات") }
            Spacer(Modifier.height(20.dp))
        }
    }
}
