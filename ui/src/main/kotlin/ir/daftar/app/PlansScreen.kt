package ir.daftar.app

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
import androidx.compose.foundation.lazy.LazyRow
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
import ir.daftar.app.ui.MoneyText
import ir.daftar.app.ui.Pill
import ir.daftar.app.ui.SectionCard
import ir.daftar.app.ui.today
import ir.daftar.core.model.BillStatus
import ir.daftar.core.model.JalaliDate
import ir.daftar.core.model.Money
import ir.daftar.core.model.ObligationKind
import ir.daftar.core.model.OccurrenceStatus
import ir.daftar.core.model.Zones

@Composable
fun PlansScreen(vm: AppViewModel, state: UiState) {
    var tab by remember { mutableStateOf("bills") }
    var showAdd by remember { mutableStateOf(false) }
    val todayJalali = remember { today() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { Text("برنامه‌ها", style = MaterialTheme.typography.headlineMedium) }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { Pill("قبوض (${state.bills.count { it.status != BillStatus.PAID }})", tab == "bills") { tab = "bills" } }
                item { Pill("تکرارشونده", tab == "rules") { tab = "rules" } }
                item { Pill("اعتبار و بسته", tab == "credits") { tab = "credits" } }
                item { Pill("بدهی و قسط", tab == "debts") { tab = "debts" } }
            }
        }

        when (tab) {
            "bills" -> {
                item {
                    Button(onClick = { showAdd = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("قبض جدید")
                    }
                }
                if (state.bills.isEmpty()) {
                    item { EmptyHint("قبضی ثبت نشده. قبوض از پیامک هم خودکار ساخته می‌شوند.") }
                }
                val sorted = state.bills.sortedWith(compareBy({ it.status == BillStatus.PAID }, { it.dueDate }))
                items(sorted, key = { it.id }) { bill ->
                    SectionCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(bill.type.label, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    bill.issuer ?: "—",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                bill.dueDate?.let { due ->
                                    val days = todayJalali.toLocalDate().until(due).days
                                    val label = when {
                                        bill.status == BillStatus.PAID -> "پرداخت‌شده"
                                        days < 0 -> "${-days} روز دیرتر"
                                        days == 0 -> "امروز"
                                        else -> "$days روز مانده"
                                    }
                                    Text(
                                        label,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (bill.status == BillStatus.PAID) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                MoneyText(bill.remainingRial, state.prefs, style = MaterialTheme.typography.titleMedium)
                                if (bill.status != BillStatus.PAID) {
                                    TextButton(onClick = { vm.markBillPaid(bill.id) }) { Text("پرداخت شد") }
                                }
                            }
                            ir.daftar.app.ui.DeleteIconButton { vm.deleteBill(bill.id) }
                        }
                    }
                }
            }

            "rules" -> {
                item {
                    Button(onClick = { showAdd = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("درآمد / پرداخت تکرارشونده")
                    }
                }
                if (state.rules.isEmpty()) {
                    item { EmptyHint("مثلاً حقوق اول ماه یا اجاره. اگر پرداخت نشود یادآوری می‌گیری.") }
                }
                items(state.rules, key = { it.id }) { rule ->
                    val occurrences = state.occurrences.filter { it.ruleId == rule.id }.sortedByDescending { it.expectedDate }.take(3)
                    SectionCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(rule.title, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "روز ${rule.expectedDay} هر ماه",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            rule.amountRial?.let { MoneyText(it, state.prefs, style = MaterialTheme.typography.bodyMedium) }
                            ir.daftar.app.ui.DeleteIconButton { vm.deleteRule(rule.id) }
                        }
                        occurrences.forEach { occurrence ->
                            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "${JalaliDate.fromLocalDate(occurrence.expectedDate).format(state.prefs.persianDigits)} — ${occurrence.status.label}",
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f),
                                    color = if (occurrence.status == OccurrenceStatus.LATE) MaterialTheme.colorScheme.error
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (occurrence.status.isOpen) {
                                    OutlinedButton(onClick = { vm.settleOccurrence(occurrence.id, true) }) {
                                        Text("ثبت شد", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            "credits" -> {
                item {
                    Button(onClick = { showAdd = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("اعتبار یا بسته جدید")
                    }
                }
                if (state.credits.isEmpty() && state.packages.isEmpty()) {
                    item { EmptyHint("کالابرگ، یارانه، شارژ هدیه و بسته‌های اینترنت اینجا می‌آیند.") }
                }
                items(state.credits, key = { it.id }) { credit ->
                    SectionCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(credit.title, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    credit.type.label,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                credit.expiresJalali?.let {
                                    Text(
                                        "انقضا ${it.format(state.prefs.persianDigits)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                MoneyText(credit.remainingRial, state.prefs)
                                OutlinedButton(onClick = { vm.spendCredit(credit.id, credit.remainingRial) }) {
                                    Text("خرج شد", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                            ir.daftar.app.ui.DeleteIconButton { vm.deleteCredit(credit.id) }
                        }
                    }
                }
                items(state.packages, key = { it.id }) { pkg ->
                    SectionCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(pkg.packageName, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    listOfNotNull(pkg.operatorLabel, pkg.volumeLabel).joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            pkg.expiresAt?.let {
                                Text(
                                    JalaliDate.of(it, Zones.IRAN).format(state.prefs.persianDigits),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            }

            else -> {
                item {
                    Button(onClick = { showAdd = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("بدهی / قسط / طلب")
                    }
                }
                if (state.obligations.isEmpty()) {
                    item { EmptyHint("قسط یا بدهی‌ات را ثبت کن تا سررسیدش یادت نرود.") }
                }
                items(state.obligations, key = { it.id }) { obligation ->
                    SectionCard {
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(obligation.title, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        obligation.kind.label,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                MoneyText(obligation.remainingRial, state.prefs)
                                ir.daftar.app.ui.DeleteIconButton { vm.deleteObligation(obligation.id) }
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (!obligation.settled) {
                                    OutlinedButton(onClick = {
                                        vm.payObligation(
                                            obligation.id,
                                            obligation.remainingRial,
                                            state.accounts.firstOrNull()?.id,
                                        )
                                    }) { Text("پرداخت کامل") }
                                } else {
                                    Text("تسویه شد", color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        when (tab) {
            "rules" -> AddRuleSheet(vm, state) { showAdd = false }
            "credits" -> AddCreditSheet(vm, state) { showAdd = false }
            "debts" -> AddObligationSheet(vm, state) { showAdd = false }
            else -> AddBillSheet(vm, state) { showAdd = false }
        }
    }
}
