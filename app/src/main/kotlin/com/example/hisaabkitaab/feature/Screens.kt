package com.example.hisaabkitaab.feature

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.core.money.formatPkr
import com.example.hisaabkitaab.core.time.Period
import java.time.LocalDate
import com.example.hisaabkitaab.core.ui.LocalAccents
import com.example.hisaabkitaab.core.ui.WeightShape
import com.example.hisaabkitaab.data.repository.AddType
import com.example.hisaabkitaab.data.local.*
import com.example.hisaabkitaab.domain.ledger.AccountKind
import com.example.hisaabkitaab.domain.ledger.EntryType
import java.time.format.DateTimeFormatter

val LocalHideAmounts = staticCompositionLocalOf { false }

/** Amount for display. Hidden amounts are absent from the semantics tree too, not just covered. */
@Composable fun money(minor: Long): String = if (LocalHideAmounts.current) stringResource(R.string.hidden_amount) else formatPkr(minor)

val Tabular = TextStyle(fontFeatureSettings = "tnum")
private val Edges = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp)

/** A heading, with its explanation behind an icon for whoever wants it. */
@Composable fun SectionTitle(text: String, info: Int? = null) = Row(Modifier.fillMaxWidth().heightIn(min = if (info != null) 48.dp else 0.dp).padding(top = if (info != null) 0.dp else 8.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    if (info != null) Info(text, info)
}
@Composable fun Info(about: String, text: Int) {
    var open by rememberSaveable { mutableStateOf(false) }
    IconButton({ open = true }) { Icon(Icons.Outlined.Info, stringResource(R.string.about, about), Modifier.size(20.dp), MaterialTheme.colorScheme.onSurfaceVariant) }
    if (open) AlertDialog({ open = false }, { TextButton({ open = false }) { Text(stringResource(R.string.close)) } }, title = { Text(about) }, text = { Text(stringResource(text)) })
}

@Composable fun Loading() = Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }

@Composable fun kindLabel(k: AccountKind) = stringResource(when (k) {
    AccountKind.CASH -> R.string.kind_cash; AccountKind.BANK -> R.string.kind_bank
    AccountKind.DIGITAL_WALLET -> R.string.kind_wallet; AccountKind.BROKER -> R.string.kind_broker; else -> R.string.kind_card
})

/** Steps between the months in [months], which are the ones with something to show. */
@Composable fun PeriodPicker(p: Period, months: List<Period>, onPick: (Period) -> Unit) {
    val before = months.lastOrNull { it.start < p.start }; val after = months.firstOrNull { it.start > p.start }
    val alone = before == null && after == null
    // Pulled out by the button's own padding, so the arrow itself lines up with everything below it.
    Row(Modifier.heightIn(min = 48.dp).offset(x = if (alone) 0.dp else (-12).dp), verticalAlignment = Alignment.CenterVertically) {
        if (!alone) IconButton({ before?.let(onPick) }, enabled = before != null) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, stringResource(R.string.previous_month)) }
        val day = DateTimeFormatter.ofPattern("d MMM")
        Text(if (p.start.dayOfMonth == 1) p.start.format(DateTimeFormatter.ofPattern("MMMM yyyy"))
            else "${p.start.format(day)} – ${p.endExclusive.minusDays(1).format(DateTimeFormatter.ofPattern("d MMM yyyy"))}", style = MaterialTheme.typography.titleMedium)
        if (!alone) IconButton({ after?.let(onPick) }, enabled = after != null) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, stringResource(R.string.next_month)) }
    }
}

@Composable internal fun Metric(label: String, minor: Long, modifier: Modifier = Modifier) = Column(modifier) {
    Text(label, style = MaterialTheme.typography.bodyMedium)
    Text(money(minor), Modifier.copyAmount(minor), style = MaterialTheme.typography.titleMedium.merge(Tabular), fontWeight = FontWeight.SemiBold)
}

@Composable private fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Card(
    Modifier.fillMaxWidth().clip(CardDefaults.shape).then(modifier), colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerLowest),
) { Column(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp), content = content) }

/** The category, unless it only says "Other", which tells the reader nothing. A name the user gave it always counts. */
@Composable
fun meaningful(r: ActivityRow): String? = r.categoryName?.takeIf { n -> LocalCategories.current[n]?.let { (it.id == "other" || it.id == "income.other") && n == "Other" } != true }
/** What to call an entry that has neither a name nor a telling category. */
@Composable
fun plainName(r: ActivityRow) = if (r.type == EntryType.INCOME) stringResource(R.string.money_received) else typeLabel(r.type)

/** A tappable list row whose text lines up with the headings and cards around it. */
@Composable
fun FlatRow(onClick: () -> Unit, title: @Composable () -> Unit, supporting: @Composable (() -> Unit)? = null, leading: @Composable (() -> Unit)? = null, trailing: @Composable (() -> Unit)? = null) =
    Row(Modifier.fillMaxWidth().clickableRow(onClick).heightIn(min = 56.dp).padding(vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        leading?.invoke()
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            ProvideTextStyle(MaterialTheme.typography.bodyLarge, title)
            if (supporting != null) CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) { ProvideTextStyle(MaterialTheme.typography.bodyMedium, supporting) }
        }
        if (trailing != null) Box(Modifier.widthIn(max = 200.dp)) { trailing() }
    }

/** A label and a figure. They share a line when they fit, and stack rather than break words when they do not. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LabelledAmount(label: String, amount: String, style: TextStyle = MaterialTheme.typography.bodyLarge) = FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Arrangement.spacedBy(2.dp)) {
    Text(label, Modifier.padding(end = 12.dp), style = style); Text(amount, style = style.merge(Tabular)) }

@Composable
fun typeLabel(t: EntryType) = stringResource(when (t) {
    EntryType.OPENING -> R.string.type_opening; EntryType.EXPENSE -> R.string.expense; EntryType.INCOME -> R.string.import_income
    EntryType.TRANSFER -> R.string.transfer; EntryType.CARD_PAYMENT -> R.string.type_card_payment; EntryType.REFUND -> R.string.type_refund
    EntryType.ADJUSTMENT -> R.string.type_adjustment; EntryType.SHARED_EXPENSE -> R.string.split_bill; EntryType.PAID_FOR_USER -> R.string.paid_for_me
    EntryType.LEND -> R.string.lent; EntryType.LOAN_REPAID_TO_USER -> R.string.got_back; EntryType.BORROW -> R.string.borrowed; EntryType.REPAY_BORROWED -> R.string.paid_back
    EntryType.CUSTODIAL_RECEIPT -> R.string.held_received; EntryType.CUSTODIAL_SPEND -> R.string.held_spent; EntryType.WRITE_OFF -> R.string.wrote_off
})

fun signOf(r: ActivityRow) = when (r.type) {
    EntryType.EXPENSE -> "−"; EntryType.INCOME, EntryType.REFUND -> "+"
    EntryType.TRANSFER, EntryType.CARD_PAYMENT, EntryType.PAID_FOR_USER -> ""
    else -> if (r.ownNet < 0) "−" else "+"
}

@Composable
fun EntryRow(r: ActivityRow, onOpen: (ActivityRow) -> Unit, showDate: Boolean = true, /** On an account's own page its name is not repeated. */ withinAccount: String? = null) {
    val title = r.title.ifBlank { meaningful(r) ?: plainName(r) }
    val moneyIn = r.type == EntryType.INCOME || r.type == EntryType.REFUND
    val note = entryNote(r, title)
    FlatRow({ onOpen(r) }, { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium) },
        supporting = (if (showDate) listOf(dayLabel(r.epochDay), note).filter { it.isNotEmpty() }.joinToString(", ") else note).takeIf { it.isNotEmpty() }?.let { { Text(it) } },
        // On the account's own page its logo would be the same on every line, so there the kind of entry stands instead.
        leading = { if (withinAccount == null) EntryFace(r) else Mark(entryIcon(r), if (moneyIn) LocalAccents.current.incomeTint else LocalAccents.current.tile) },
        trailing = { Text(signOf(r) + money(r.amountMinor), Modifier.copyAmount(if (signOf(r) == "−") -r.amountMinor else r.amountMinor), style = MaterialTheme.typography.bodyLarge.merge(Tabular), textAlign = TextAlign.End, fontWeight = FontWeight.SemiBold,
            color = if (moneyIn) LocalAccents.current.income else MaterialTheme.colorScheme.onSurface) })
}

@Composable
fun ActivityScreen(vm: LedgerViewModel, rows: List<ActivityRow>?, accounts: List<AccountBalance>, categories: List<CategoryEntity>, onAdd: () -> Unit, onOpen: (ActivityRow) -> Unit) {
    val f by vm.filter.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf(f.query) } // Local, so typing never waits for the search.
    var filtering by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(query, { query = it; vm.filter.value = f.copy(query = it) }, Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            label = { Text(stringResource(R.string.search)) }, leadingIcon = { Icon(Icons.Outlined.Search, null) }, singleLine = true,
            trailingIcon = if (query.isEmpty()) null else ({ IconButton({ query = ""; vm.filter.value = f.copy(query = "") }) { Icon(Icons.Outlined.Close, stringResource(R.string.clear_search)) } }))
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
            FilterChip(f.extraCount > 0, { filtering = true }, { Text(if (f.extraCount > 0) stringResource(R.string.filters_count, f.extraCount) else stringResource(R.string.filters)) }, leadingIcon = { Icon(Icons.Outlined.FilterList, null) })
            listOf(null, AddType.EXPENSE, AddType.INCOME, AddType.TRANSFER).forEach { t ->
                FilterChip(f.type == t && !f.people, { vm.filter.value = f.copy(type = t, people = false) }, { Text(if (t == AddType.INCOME) stringResource(R.string.import_income) else t?.let { addTypeLabel(it) } ?: stringResource(R.string.all)) })
            }
            FilterChip(f.people, { vm.filter.value = f.copy(type = null, people = !f.people) }, { Text(stringResource(R.string.people_refunds)) })
        }
        when {
            rows == null -> Loading()
            rows.isEmpty() -> if (f == ActivityFilter()) Empty(stringResource(R.string.no_activity), stringResource(R.string.add_transaction), onClick = onAdd) else Empty(stringResource(R.string.no_match))
            else -> LazyColumn(contentPadding = Edges) {
                rows.groupBy { it.epochDay }.forEach { (day, list) ->
                    item(key = "d$day") { Text(shortDay(day), Modifier.padding(top = 12.dp).semantics { heading() }, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    items(list, key = { it.id }) { EntryRow(it, onOpen, showDate = false) }
                }
                if (rows.size >= f.limit) item { TextButton({ vm.filter.value = f.copy(limit = f.limit + 200) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.show_more)) } }
            }
        }
    }
    if (filtering) FilterDialog(f, accounts, categories, { filtering = false }) { vm.filter.value = it }
}

/** One account on one line. A second line appears only when something needs doing. */
@Composable
fun AccountRow(a: AccountBalance, check: ReconciliationState?, onClick: () -> Unit) = Row(Modifier.fillMaxWidth().clickableRow(onClick).heightIn(min = 60.dp).padding(horizontal = 14.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    val card = a.kind == AccountKind.CREDIT_CARD
    InstitutionIcon(a.name, a.kind)
    Column(Modifier.weight(1f)) {
        Text(a.name, style = MaterialTheme.typography.titleMedium)
        if (a.known && outdated(check)) Text(stringResource(R.string.needs_check), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
    }
    Column(horizontalAlignment = Alignment.End) {
        if (!a.known && !card) Text(stringResource(R.string.add_balance), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
        else Text(money(if (card) Math.abs(a.balanceMinor) else a.balanceMinor), Modifier.copyAmount(if (card) Math.abs(a.balanceMinor) else a.balanceMinor), style = MaterialTheme.typography.titleMedium.merge(Tabular))
        if (card && a.balanceMinor != 0L) Text(stringResource(if (a.balanceMinor > 0) R.string.prepaid else R.string.owed), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun WalletsScreen(vm: LedgerViewModel, plan: PlanView?, onBroker: (String) -> Unit, o: Overview?, checks: Map<String, ReconciliationState>, people: List<PersonBalance>, onPerson: (String) -> Unit, funds: List<FundBalance>, onFund: (String) -> Unit, onAddFund: () -> Unit, onOpen: (String) -> Unit, onAddAccount: () -> Unit) {
    val brokers by vm.brokers.collectAsStateWithLifecycle(); val values by vm.brokerValues.collectAsStateWithLifecycle()
    var investing by remember { mutableStateOf(false) }
    if (investing && plan != null) InvestDialog(plan) { investing = false }
    if (o == null) return Loading()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = Edges, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val (liquid, cards) = o.accounts.filter { !it.archived }.partition { it.kind.isLiquid }
        if (liquid.isEmpty() && cards.isEmpty()) item { Empty(stringResource(R.string.no_accounts), stringResource(R.string.add_account), onClick = onAddAccount) }
        listOf(R.string.liquid_accounts to liquid, R.string.credit_cards to cards, R.string.archived to o.accounts.filter { it.archived }).forEach { (title, list) ->
            if (list.isNotEmpty()) item { if (list === liquid) Box(Modifier.padding(top = 8.dp).semantics(mergeDescendants = true) { heading() }) { LabelledAmount(stringResource(title), money(o.liquid), MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)) } else SectionTitle(stringResource(title)) }
            if (list.isNotEmpty()) item { Column(Modifier.fillMaxWidth().clip(CardDefaults.shape).background(MaterialTheme.colorScheme.surfaceContainerLowest)) { list.forEach { a -> AccountRow(a, checks[a.id]) { onOpen(a.id) } } } }
        }
        if (brokers.isNotEmpty()) {
            item { SectionTitle(stringResource(R.string.brokers)) }
            items(brokers, key = { "k" + it.id }) { b -> BrokerRow(b, values.firstOrNull { it.accountId == b.id }) { onBroker(b.id) } }
            if (plan != null) item { FlatRow({ investing = true }, { Text(stringResource(R.string.free_to_invest)) }, supporting = { Text(stringResource(R.string.see_calculation)) }, trailing = { Text(money(com.example.hisaabkitaab.domain.budget.InvestPlanner.plan(plan.inputs, plan.payables).free), style = MaterialTheme.typography.titleMedium.merge(Tabular)) }) }
        }
        item { TextButton(onAddAccount) { Icon(Icons.Outlined.Add, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.add_account)) } }
        item { SectionTitle(stringResource(R.string.funds), R.string.funds_note) }
        items(funds, key = { "f" + it.id }) { f -> FundRow(f) { onFund(f.id) } }
        item { TextButton(onAddFund) { Icon(Icons.Outlined.Add, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.add_fund)) } }
        if (people.isNotEmpty()) {
            item { SectionTitle(stringResource(R.string.people)) }
            items(people.filter { !it.archived || it.owesMe > 0 || it.iOwe > 0 }, key = { "p" + it.id }) { p -> PersonRow(p) { onPerson(p.id) } }
            val archived = people.filter { it.archived && it.owesMe == 0L && it.iOwe == 0L }
            items(archived, key = { "p" + it.id }) { p -> PersonRow(p) { onPerson(p.id) } }
        }
    }
}

/** The three questions first: what came in and went out, where it went, what changed. Everything else is one tap away under its own name. */
@Composable
fun InsightsScreen(vm: LedgerViewModel, data: DataViewModel, o: Overview?, budgets: List<BudgetProgress>, trend: List<MonthBar>, events: List<EventTotal>, categories: List<CategoryEntity>, onActivity: (ActivityFilter) -> Unit, onAdd: () -> Unit, /** Null until there is an account to plan with. */ onPlan: (() -> Unit)?, onReviewMonth: () -> Unit, onEvent: (String) -> Unit, onAddEvent: () -> Unit, onBudget: (BudgetProgress?) -> Unit) {
    val x by vm.insight.collectAsStateWithLifecycle(); val q by vm.insightQuery.collectAsStateWithLifecycle()
    val i = x
    if (o == null || i == null) return Loading()
    val busy by data.busy.collectAsStateWithLifecycle()
    var reportStart by rememberSaveable { mutableStateOf<Long?>(null) }
    var reportEnd by rememberSaveable { mutableStateOf<Long?>(null) }
    val saveReport = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        val start = reportStart
        val end = reportEnd
        reportStart = null
        reportEnd = null
        if (uri != null && start != null && end != null) {
            data.exportMonthlyReport(uri, Period(LocalDate.ofEpochDay(start), LocalDate.ofEpochDay(end)))
        }
    }
    var filtering by rememberSaveable { mutableStateOf(false) }
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    val name = { id: String -> categories.find { it.id == id }?.name.orEmpty() }
    val before = dayRange(i.window.beforeStart, i.window.beforeEnd.minusDays(1))
    val inside = ActivityFilter(from = i.window.start.toEpochDay(), to = i.window.endExclusive.toEpochDay() - 1, accountId = q.accountId)
    val custom = q.from != null && q.to != null
    LazyColumn(Modifier.fillMaxSize(), contentPadding = Edges, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val months by vm.months.collectAsStateWithLifecycle()
            Box(Modifier.weight(1f)) { if (custom) Text(dayRange(i.window.start, i.window.endExclusive.minusDays(1)), style = MaterialTheme.typography.titleMedium) else PeriodPicker(o.period, months) { vm.period.value = it } }
            IconButton({ filtering = true }) { BadgedBox({ if (q != InsightQuery()) Badge() }) { Icon(Icons.Outlined.Tune, stringResource(R.string.filter_insights)) } }
        } }
        item(key = "monthly-pdf") {
            Column {
                FilledTonalButton(
                    onClick = {
                        reportStart = o.period.start.toEpochDay()
                        reportEnd = o.period.endExclusive.toEpochDay()
                        saveReport.launch("hisaab-kitaab-${o.period.start}.pdf")
                    },
                    enabled = !busy && reportStart == null,
                ) {
                    Icon(Icons.Outlined.FileDownload, null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.monthly_report_download))
                }
                if (q != InsightQuery()) Text(stringResource(R.string.monthly_report_scope), color = soft, style = MaterialTheme.typography.bodySmall)
            }
        }
        if (q != InsightQuery()) item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            q.accountId?.let { id -> InputChip(true, { vm.insightQuery.value = q.copy(accountId = null) }, { Text(o.accounts.find { it.id == id }?.name.orEmpty()) }, trailingIcon = { Icon(Icons.Outlined.Close, stringResource(R.string.remove)) }) }
            if (custom) InputChip(true, { vm.insightQuery.value = q.copy(from = null, to = null) }, { Text(stringResource(R.string.custom_dates)) }, trailingIcon = { Icon(Icons.Outlined.Close, stringResource(R.string.remove)) })
        } }
        if (i.now.isEmpty()) item { Empty(stringResource(R.string.no_activity), stringResource(R.string.add_transaction), onClick = onAdd) }
        else {
            item { Panel { Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Compared(R.string.income, i.income, i.before.sumOf { it.income }, i.before.isNotEmpty(), before, Modifier.weight(1f)); Compared(R.string.spending, i.spending, i.before.sumOf { it.spending }, i.before.isNotEmpty(), before, Modifier.weight(1f)) } } }
            com.example.hisaabkitaab.domain.insight.InsightMath.shift(i.categories, i.categoriesBefore)?.let { c -> item(key = "shift") {
                FlatRow({ onActivity(inside.copy(categoryId = c.categoryId)) }, { Text(if (c.before <= 0) stringResource(R.string.shift_new, name(c.categoryId), money(c.now)) else stringResource(if (c.by > 0) R.string.shift_up else R.string.shift_down, name(c.categoryId), money(Math.abs(c.by)))) },
                    leading = { Icon(if (c.by > 0) Icons.Outlined.NorthEast else Icons.Outlined.SouthEast, null, tint = soft) }, trailing = { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = soft) }) } }
            item { SectionTitle(stringResource(R.string.spending_by_category)) }
            if (i.categories.isEmpty()) item { Text(stringResource(R.string.no_spending), color = soft) }
            // Shares are of everything spent. A category with more refunds than spending has none.
            val spent = i.categories.values.sumOf { maxOf(0, it) }.coerceAtLeast(1)
            items(i.categories.entries.sortedByDescending { it.value }, key = { "c" + it.key }) { (id, minor) ->
                val share = maxOf(0, minor).toDouble() / spent
                Row(Modifier.fillMaxWidth().clickableRow { onActivity(inside.copy(categoryId = id)) }.padding(vertical = 6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Mark(categoryIcon(categories.find { it.id == id }), LocalAccents.current.spendingTint); Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
                    LabelledAmount(name(id), if (minor <= 0) money(minor) else stringResource(R.string.amount_share, money(minor), if (share < .01) "<1" else "${Math.round(share * 100)}"))
                    LinearProgressIndicator({ share.toFloat() }, Modifier.fillMaxWidth().height(6.dp), color = LocalAccents.current.spending, trackColor = LocalAccents.current.tile, drawStopIndicator = {})
                } }
            }
        }
        @Composable fun Part(title: Int, content: @Composable ColumnScope.() -> Unit) = Panel { Text(stringResource(title), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold); content() }
        if (trend.any { it.income > 0 || it.spending > 0 }) item(key = "trend") { Part(R.string.trend_title) { TrendChart(trend, o.period) { if (it in vm.months.value) vm.period.value = it } } }
        item(key = "flow") { Part(R.string.cash_flow) { Row { Metric(stringResource(R.string.cash_in), o.totals.inflow, Modifier.weight(1f)); Metric(stringResource(R.string.cash_out), o.totals.outflow, Modifier.weight(1f)) } } }
        item(key = "pace") { Part(R.string.how_it_goes) { PaceCard(vm, o) } }
        item(key = "replay") { val live by vm.weights.collectAsStateWithLifecycle(); if (live?.takeIf { it.first == o.period }?.second?.isNotEmpty() == true) Part(R.string.replay) { ReplayCard(vm, o) } }
        item(key = "regular") { val items by vm.recurring.collectAsStateWithLifecycle(); if (items.any { !it.income && it.status == RecurringStatus.ACTIVE }) Part(R.string.regular_costs) { RegularCard(vm) } }
        item(key = "budgets") { Part(R.string.budgets) { if (budgets.isEmpty()) Text(stringResource(R.string.no_budgets)); budgets.forEach { b -> BudgetRow(b) { onBudget(b) } }; FilledTonalButton({ onBudget(null) }) { Text(stringResource(R.string.set_budget)) } } }
        item(key = "events") { Part(R.string.events) { if (events.isEmpty()) Text(stringResource(R.string.events_help), color = soft); events.forEach { e -> EventRow(e) { onEvent(e.id) } }; FilledTonalButton(onAddEvent) { Text(stringResource(R.string.add_event)) } } }
        if (onPlan != null) item(key = "plan") { FlatRow(onPlan, { Text(stringResource(R.string.spending_plan)) }, leading = { Icon(Icons.Outlined.Calculate, null, tint = soft) }, trailing = { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = soft) }) }
        item(key = "review") { FlatRow(onReviewMonth, { Text(stringResource(R.string.monthly_review)) }, leading = { Icon(Icons.Outlined.EventAvailable, null, tint = soft) }, trailing = { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = soft) }) }
    }
    if (filtering) InsightFilter(o.accounts.filter { !it.archived && (it.kind.isLiquid || it.kind == AccountKind.CREDIT_CARD) }, q, { filtering = false }) { vm.insightQuery.value = it; filtering = false }
}

@Composable
private fun Compared(label: Int, now: Long, was: Long, known: Boolean, range: String, modifier: Modifier) = Column(modifier.semantics(mergeDescendants = true) {}) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) { Box(Modifier.size(11.dp, 10.dp).background(if (label == R.string.income) LocalAccents.current.income else LocalAccents.current.spending, androidx.compose.foundation.shape.RoundedCornerShape(3.dp))); Text(stringResource(label), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    Text(money(now), style = MaterialTheme.typography.titleLarge.merge(Tabular), fontWeight = FontWeight.SemiBold, maxLines = 1, autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(12.sp, MaterialTheme.typography.titleLarge.fontSize, 1.sp))
    // The same number of days, so a month that has just begun is not compared with a whole one.
    if (known) Text(if (now == was) stringResource(R.string.same_as_range, range) else stringResource(if (now > was) R.string.more_than_range else R.string.less_than_range, money(Math.abs(now - was)), range), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

private fun dayRange(a: java.time.LocalDate, b: java.time.LocalDate): String { val f = DateTimeFormatter.ofPattern("d MMM"); return if (a == b) a.format(f) else if (a.month == b.month && a.year == b.year) "${a.dayOfMonth}–${b.format(f)}" else "${a.format(f)} – ${b.format(f)}" }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InsightFilter(accounts: List<AccountBalance>, q: InsightQuery, close: () -> Unit, apply: (InsightQuery) -> Unit) {
    val today = java.time.LocalDate.now().toEpochDay()
    var account by rememberSaveable { mutableStateOf(q.accountId) }; var from by rememberSaveable { mutableStateOf(q.from) }; var to by rememberSaveable { mutableStateOf(q.to) }
    val all = stringResource(R.string.all_accounts)
    FormSheet(q != InsightQuery(account, from, to), close) {
    Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp), Arrangement.spacedBy(8.dp)) {
        Picker(stringResource(R.string.account), listOf<String?>(null) + accounts.map { it.id }, account, { id -> accounts.find { it.id == id }?.name ?: all }, false) { account = it }
        Row(Modifier.fillMaxWidth().clickableRow { if (from == null) { from = today - 29; to = today } else { from = null; to = null } }.heightIn(min = 48.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) { Text(stringResource(R.string.custom_dates)); Switch(from != null, null) }
        from?.let { f -> DateButton(stringResource(R.string.from_day, shortDate(f)), f) { from = it; if (to!! < it) to = it } }
        to?.let { d -> DateButton(stringResource(R.string.to_day, shortDate(d)), d, min = from) { to = it } }
        Button({ apply(InsightQuery(account, from, to)) }, Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 48.dp)) { Text(stringResource(R.string.apply)) }
    }
}
}
