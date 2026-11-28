package ir.daftar.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.daftar.app.ui.CategoryDot
import ir.daftar.app.ui.ChartPalette
import ir.daftar.app.ui.DayBars
import ir.daftar.app.ui.DonutChart
import ir.daftar.app.ui.EmptyHint
import ir.daftar.app.ui.LabeledValue
import ir.daftar.app.ui.MoneyText
import ir.daftar.app.ui.MonthSwitcher
import ir.daftar.app.ui.Pill
import ir.daftar.app.ui.SectionCard
import ir.daftar.app.ui.today
import ir.daftar.core.model.AppPreferences
import ir.daftar.core.model.Bill
import ir.daftar.core.model.BillStatus
import ir.daftar.core.model.BillType
import ir.daftar.core.model.Category
import ir.daftar.core.model.JalaliDate
import ir.daftar.core.model.Money
import ir.daftar.core.model.OccurrenceStatus
import ir.daftar.core.model.TxDirection
import ir.daftar.core.model.Zones
import ir.daftar.forecast.BudgetLevel
import ir.daftar.forecast.ForecastEngine
import ir.daftar.forecast.ReportEngine
import ir.daftar.forecast.UpcomingItem
import java.time.ZoneId

private val zone: ZoneId = Zones.IRAN

private fun categoryOf(categories: List<Category>, id: String?): Category? =
    categories.firstOrNull { it.id == id }

private fun categoryColor(category: Category?): Color =
    if (category == null) ChartPalette[0] else Color(category.colorArgb)

private fun directionLabel(direction: TxDirection): String = when (direction) {
    TxDirection.INCOME, TxDirection.DEBT_IN -> "درآمد"
    TxDirection.TRANSFER -> "انتقال"
    TxDirection.FEE -> "کارمزد"
    else -> "هزینه"
}

// --------------------------------------------------------------------- home

@Composable
fun HomeScreen(
    vm: AppViewModel,
    state: UiState,
    focusTransactionId: String?,
    onFocusHandled: () -> Unit,
    onOpenTab: (Int) -> Unit,
) {
    val report = remember { ReportEngine(zone) }
    val forecastEngine = remember { ForecastEngine(zone) }
    val todayJalali = remember { today() }
    val summary = remember(state.transactions, state.monthKey) {
        report.summary(state.transactions, state.monthKey)
    }
    val budgetList = remember(state.transactions, state.categories, state.monthKey) {
        forecastEngine.budgets(state.transactions, state.categories, state.monthKey).take(3)
    }
    val upcoming = remember(state.bills, state.obligations, state.occurrences, todayJalali) {
        runCatching {
            forecastEngine.upcoming(state.bills, state.obligations, emptyList(), todayJalali, days = 21)
        }.getOrDefault(emptyList())
    }
    val averageDaily = remember(state.transactions, todayJalali) {
        forecastEngine.averageDailyVariableExpense(state.transactions, todayJalali)
    }
    val forecast = remember(state.totalBalance, summary, upcoming, averageDaily, todayJalali) {
        val commitments = upcoming.filter { it.amountRial > 0 }.sumOf { it.amountRial }
        forecastEngine.forecast(
            currentBalanceRial = state.totalBalance,
            expectedIncomeRial = 0,
            knownCommitmentsRial = commitments,
            averageDailyVariableExpenseRial = averageDaily,
            today = todayJalali,
        )
    }

    var reasonTx by remember { mutableStateOf<ir.daftar.core.model.Transaction?>(null) }
    LaunchedEffect(focusTransactionId, state.transactions) {
        if (focusTransactionId != null) {
            val tx = state.transactions.firstOrNull { it.id == focusTransactionId }
            if (tx != null) reasonTx = tx
            onFocusHandled()
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("دفتر", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        todayJalali.formatLong(state.prefs.persianDigits),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Pill(text = "گزارش", selected = false, onClick = { onOpenTab(2) })
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary),
                shape = MaterialTheme.shapes.large,
            ) {
                Column(Modifier.padding(20.dp)) {
                    Text(
                        "مانده کل",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.75f),
                    )
                    MoneyText(
                        amountRial = state.totalBalance,
                        prefs = state.prefs,
                        style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            Text(
                                "خرج این ماه",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.7f),
                            )
                            MoneyText(
                                summary.expenseRial, state.prefs,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                        }
                        Column {
                            Text(
                                "درآمد این ماه",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.7f),
                            )
                            MoneyText(
                                summary.incomeRial, state.prefs,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                        }
                        Column {
                            Text(
                                "باقی‌مانده",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.7f),
                            )
                            MoneyText(
                                summary.savedRial, state.prefs, signed = true,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                        }
                    }
                }
            }
        }

        if (state.needsReason.isNotEmpty()) {
            item {
                SectionCard(
                    title = "${state.needsReason.size} تراکنش بی‌علت",
                    trailing = {
                        Pill("همه", false) { onOpenTab(1) }
                    },
                ) {
                    val tx = state.needsReason.first()
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { reasonTx = tx },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                tx.merchant ?: directionLabel(tx.direction),
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                JalaliDate.of(tx.occurredAt, zone).formatLong(state.prefs.persianDigits),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        MoneyText(-tx.amountRial, state.prefs, signed = true, color = MaterialTheme.colorScheme.error)
                    }
                    if (state.needsReason.size > 1) {
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            state.needsReason.drop(1).take(3).forEach { other ->
                                Pill(
                                    text = Money.compact(other.amountRial, state.prefs.currency, state.prefs.persianDigits),
                                    selected = false,
                                ) { reasonTx = other }
                            }
                        }
                    }
                }
            }
        }

        item {
            SectionCard(title = "می‌شه این ماه چقدر خرج کرد؟") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MoneyText(
                        forecast.safeToSpendRial,
                        state.prefs,
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        "تا آخر ماه ${JalaliDate.monthName(todayJalali.month)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(8.dp))
                LabeledValue("تعهدهای پیش‌رو", Money.format(upcoming.sumOf { it.amountRial }, state.prefs.currency, state.prefs.persianDigits))
                LabeledValue(
                    "پیش‌بینی مانده آخر ماه",
                    Money.format(forecast.endOfMonthBalanceRial, state.prefs.currency, state.prefs.persianDigits),
                )
                if (forecast.shortfallRial > 0) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "هشدار: تا آخر ماه ${Money.format(forecast.shortfallRial, state.prefs.currency, state.prefs.persianDigits)} کم می‌آید",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }

        if (upcoming.isNotEmpty()) {
            item {
                SectionCard(title = "پیش‌رو", trailing = { Pill("برنامه‌ها", false) { onOpenTab(3) } }) {
                    upcoming.take(5).forEach { item ->
                        UpcomingRow(item, state.prefs)
                    }
                }
            }
        }

        if (budgetList.isNotEmpty()) {
            item {
                SectionCard(title = "بودجه دسته‌ها") {
                    budgetList.forEach { budget ->
                        Column(Modifier.padding(vertical = 6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(budget.title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                Text(
                                    "${Money.compact(budget.spentRial, state.prefs.currency, state.prefs.persianDigits)} / ${Money.compact(budget.limitRial, state.prefs.currency, state.prefs.persianDigits)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            LinearProgressIndicator(
                                progress = { budget.ratio.toFloat().coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth().height(6.dp),
                                color = when (budget.level) {
                                    BudgetLevel.OVER -> MaterialTheme.colorScheme.error
                                    BudgetLevel.WARNING -> Color(0xFFD9A44B)
                                    else -> MaterialTheme.colorScheme.primary
                                },
                            )
                        }
                    }
                }
            }
        }

        item {
            SectionCard(
                title = "آخرین تراکنش‌ها",
                trailing = { Pill("همه", false) { onOpenTab(1) } },
            ) {
                val recent = state.transactions.take(6)
                if (recent.isEmpty()) {
                    EmptyHint("هنوز تراکنشی نیست. پیامک‌های بانکی خودکار خوانده می‌شوند.")
                } else {
                    recent.forEach { tx ->
                        TransactionRow(tx, state, onClick = { if (tx.reasonStatus == ir.daftar.core.model.ReasonStatus.NEEDS_REASON) reasonTx = tx })
                    }
                }
            }
        }
    }

    reasonTx?.let { tx ->
        ReasonSheet(vm = vm, state = state, transaction = tx, onDismiss = { reasonTx = null })
    }
}

@Composable
fun UpcomingRow(item: UpcomingItem, prefs: AppPreferences) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.foundation.layout.Box(
            Modifier.size(6.dp).background(MaterialTheme.colorScheme.primary, CircleShape),
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(item.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                JalaliDate.fromLocalDate(item.dueDate).formatLong(prefs.persianDigits),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        MoneyText(item.amountRial, prefs, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun TransactionRow(
    tx: ir.daftar.core.model.Transaction,
    state: UiState,
    onClick: () -> Unit,
) {
    val category = categoryOf(state.categories, tx.categoryId)
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(34.dp).background(categoryColor(category).copy(alpha = 0.16f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            CategoryDot(category?.colorArgb ?: 0xFF6B8E7B)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                tx.merchant ?: tx.reason ?: category?.title ?: directionLabel(tx.direction),
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                buildString {
                    append(JalaliDate.of(tx.occurredAt, zone).format(state.prefs.persianDigits))
                    val label = category?.title
                    if (label != null) append(" · ").append(label)
                    if (tx.reasonStatus == ir.daftar.core.model.ReasonStatus.NEEDS_REASON) append(" · بی‌علت")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        val signed = if (tx.direction.isIncome) tx.amountRial else -tx.amountRial
        val color = when {
            tx.direction == TxDirection.TRANSFER -> MaterialTheme.colorScheme.onSurfaceVariant
            tx.direction.isIncome -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.onSurface
        }
        MoneyText(signed, state.prefs, signed = true, style = MaterialTheme.typography.bodyMedium, color = color)
    }
}

// --------------------------------------------------------------------- transactions

@Composable
fun TransactionsScreen(vm: AppViewModel, state: UiState) {
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("all") }
    var selected by remember { mutableStateOf<ir.daftar.core.model.Transaction?>(null) }
    var editing by remember { mutableStateOf<ir.daftar.core.model.Transaction?>(null) }

    val filtered = remember(state.transactions, query, filter) {
        state.transactions.filter { tx ->
            val matchesQuery = query.isBlank() ||
                tx.merchant?.contains(query, true) == true ||
                tx.reason?.contains(query, true) == true ||
                tx.note?.contains(query, true) == true
            val matchesFilter = when (filter) {
                "expense" -> tx.direction.isSpending
                "income" -> tx.direction.isIncome
                "reason" -> tx.reasonStatus == ir.daftar.core.model.ReasonStatus.NEEDS_REASON
                else -> true
            }
            matchesQuery && matchesFilter
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Text("تراکنش‌ها", style = MaterialTheme.typography.headlineMedium)
        }
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("جست‌وجو در علت، فروشنده یا یادداشت") },
                singleLine = true,
                shape = MaterialTheme.shapes.small,
            )
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { Pill("همه", filter == "all") { filter = "all" } }
                item { Pill("هزینه", filter == "expense") { filter = "expense" } }
                item { Pill("درآمد", filter == "income") { filter = "income" } }
                item { Pill("بی‌علت (${state.needsReason.size})", filter == "reason") { filter = "reason" } }
            }
        }
        if (filtered.isEmpty()) {
            item { EmptyHint("چیزی با این فیلتر پیدا نشد.") }
        }
        items(filtered, key = { it.id }) { tx ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            ) {
                Box(Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) {
                    TransactionRow(tx, state) { selected = tx }
                }
            }
        }
    }

    selected?.let { tx ->
        TransactionDetailSheet(
            tx = tx,
            state = state,
            onDismiss = { selected = null },
            onDelete = {
                vm.deleteTransaction(tx.id)
                selected = null
            },
            onReason = {
                selected = null
            },
            onEdit = {
                editing = tx
                selected = null
            },
        )
    }

    editing?.let { tx ->
        EditTransactionSheet(vm = vm, state = state, tx = tx, onDismiss = { editing = null })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TransactionDetailSheet(
    tx: ir.daftar.core.model.Transaction,
    state: UiState,
    onDismiss: () -> Unit,
    onDelete: () -> Unit,
    onReason: () -> Unit,
    onEdit: () -> Unit,
) {
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(20.dp)) {
            Text(tx.merchant ?: tx.reason ?: "تراکنش", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(10.dp))
            MoneyText(
                if (tx.direction.isIncome) tx.amountRial else -tx.amountRial,
                state.prefs,
                signed = true,
                style = MaterialTheme.typography.headlineMedium,
            )
            Spacer(Modifier.height(12.dp))
            LabeledValue("تاریخ", JalaliDate.of(tx.occurredAt, zone).formatLong(state.prefs.persianDigits))
            LabeledValue("نوع", directionLabel(tx.direction))
            LabeledValue("منبع", if (tx.source == ir.daftar.core.model.TxSource.SMS) "پیامک" else "دستی")
            LabeledValue("علت", tx.reason ?: "—")
            LabeledValue("حساب", state.accounts.firstOrNull { it.id == tx.accountId }?.title ?: "—")
            LabeledValue("کارمزد", Money.format(tx.feeRial, state.prefs.currency, state.prefs.persianDigits))
            if (tx.balanceAfterRial != null) {
                LabeledValue("مانده پس از تراکنش", Money.format(tx.balanceAfterRial!!, state.prefs.currency, state.prefs.persianDigits))
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                androidx.compose.material3.Button(onClick = onEdit, modifier = Modifier.weight(1f)) {
                    Text("ویرایش")
                }
                androidx.compose.material3.OutlinedButton(onClick = onReason, modifier = Modifier.weight(1f)) {
                    Text("ویرایش علت")
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                androidx.compose.material3.OutlinedButton(
                    onClick = onDelete,
                    modifier = Modifier.weight(1f),
                    colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                ) {
                    Text("حذف")
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

// --------------------------------------------------------------------- reports

@Composable
fun ReportsScreen(vm: AppViewModel, state: UiState) {
    val report = remember { ReportEngine(zone) }
    val forecastEngine = remember { ForecastEngine(zone) }
    val summary = remember(state.transactions, state.monthKey) { report.summary(state.transactions, state.monthKey) }
    val categoryTotals = remember(state.transactions, state.categories, state.monthKey) {
        report.categoryTotals(state.transactions, state.categories, state.monthKey)
    }
    val daily = remember(state.transactions, state.monthKey) {
        report.dailyExpenses(state.transactions, state.monthKey)
    }
    val topMerchants = remember(state.transactions, state.monthKey) {
        report.topMerchants(state.transactions, state.monthKey)
    }
    val series = remember(state.transactions) {
        report.monthlySeries(state.transactions, state.selectedMonth, 6)
    }
    val anomalies = remember(state.transactions, state.categories) {
        forecastEngine.anomalies(state.transactions, state.categories, state.selectedMonth)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { Text("گزارش", style = MaterialTheme.typography.headlineMedium) }
        item {
            MonthSwitcher(
                month = state.selectedMonth,
                persianDigits = state.prefs.persianDigits,
                onPrev = vm::previousMonth,
                onNext = vm::nextMonth,
            )
        }
        item {
            SectionCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        Text("درآمد", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        MoneyText(summary.incomeRial, state.prefs, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    }
                    Column {
                        Text("هزینه", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        MoneyText(summary.expenseRial, state.prefs, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.error)
                    }
                    Column {
                        Text("پس‌انداز", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        MoneyText(summary.savedRial, state.prefs, signed = true, style = MaterialTheme.typography.titleMedium)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "نرخ پس‌انداز: ${"%.0f".format(summary.savingsRate * 100)}٪",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            SectionCard(title = "سهم دسته‌ها") {
                if (categoryTotals.isEmpty()) {
                    EmptyHint("همین که تراکنش‌ها علت بگیرند، این نمودار پر می‌شود.")
                } else {
                    DonutChart(
                        slices = categoryTotals.map { it.title to it.totalRial },
                        centerLabel = "خرج ماه",
                        centerValue = Money.compact(summary.expenseRial, state.prefs.currency, state.prefs.persianDigits),
                    )
                    categoryTotals.take(6).forEachIndexed { index, total ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            androidx.compose.foundation.layout.Box(
                                Modifier.size(10.dp).background(ChartPalette[index % ChartPalette.size], CircleShape),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(total.title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            Text(
                                "${"%.0f".format(total.share * 100)}٪",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.width(10.dp))
                            MoneyText(total.totalRial, state.prefs, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
        item {
            SectionCard(title = "خرج روزبه‌روز") {
                if (daily.isEmpty()) {
                    EmptyHint("برای این ماه خرجی ثبت نشده.")
                } else {
                    DayBars(
                        values = (1..JalaliDate.monthLength(state.selectedMonth.year, state.selectedMonth.month)).map { day ->
                            daily.firstOrNull { it.date.day == day }?.expenseRial ?: 0L
                        },
                    )
                }
            }
        }
        if (anomalies.isNotEmpty()) {
            item {
                SectionCard(title = "خرج غیرعادی") {
                    anomalies.take(3).forEach { anomaly ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(anomaly.title, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "معمول: ${Money.compact(anomaly.usualRial, state.prefs.currency, state.prefs.persianDigits)} — ${"%.1f".format(anomaly.ratio)} برابر",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            MoneyText(anomaly.currentRial, state.prefs, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
        if (topMerchants.isNotEmpty()) {
            item {
                SectionCard(title = "پرفروش‌ترین فروشنده‌ها") {
                    topMerchants.forEach { merchant ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                            Text(merchant.merchant, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${merchant.count} بار", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.width(10.dp))
                            MoneyText(merchant.totalRial, state.prefs, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
        item {
            SectionCard(title = "شش ماه گذشته") {
                val max = series.maxOfOrNull { maxOf(it.expenseRial, it.incomeRial) } ?: 0L
                series.forEach { month ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            JalaliDate.monthName(month.periodKey.substring(5).toIntOrNull() ?: 1),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.width(52.dp),
                        )
                        Column(Modifier.weight(1f)) {
                            LinearProgressIndicator(
                                progress = { if (max == 0L) 0f else (month.expenseRial.toFloat() / max) },
                                modifier = Modifier.fillMaxWidth().height(6.dp),
                                color = MaterialTheme.colorScheme.error,
                            )
                            Spacer(Modifier.height(3.dp))
                            LinearProgressIndicator(
                                progress = { if (max == 0L) 0f else (month.incomeRial.toFloat() / max) },
                                modifier = Modifier.fillMaxWidth().height(6.dp),
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        MoneyText(month.savedRial, state.prefs, signed = true, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}
