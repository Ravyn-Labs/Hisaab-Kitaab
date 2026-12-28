package com.example.hisaabkitaab.feature

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.domain.ledger.EntryType
import com.example.hisaabkitaab.data.repository.DraftMatch
import com.example.hisaabkitaab.data.local.RuleField
import com.example.hisaabkitaab.core.ui.LocalAccents
import com.example.hisaabkitaab.app.AppLock
import com.example.hisaabkitaab.app.UiPrefs
import com.example.hisaabkitaab.data.repository.EditableEntry
import com.example.hisaabkitaab.core.money.Money
import com.example.hisaabkitaab.core.money.formatPkr
import com.example.hisaabkitaab.data.local.ActivityRow
import com.example.hisaabkitaab.data.local.CategoryDirection
import com.example.hisaabkitaab.data.local.CaptureDraftEntity
import com.example.hisaabkitaab.data.repository.AddType
import com.example.hisaabkitaab.domain.scale.Tarazu
import com.example.hisaabkitaab.data.local.BudgetProgress
import com.example.hisaabkitaab.data.local.DueItem
import com.example.hisaabkitaab.data.local.bank
import com.example.hisaabkitaab.data.local.RefundTarget
import com.example.hisaabkitaab.domain.capture.Direction
import com.example.hisaabkitaab.data.repository.CommandResult
import com.example.hisaabkitaab.data.repository.CaptureResult
import com.example.hisaabkitaab.platform.notifications.CaptureSettings
import com.example.hisaabkitaab.platform.notifications.ReviewNotifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** A request from outside the UI. Shared text is untrusted and only ever prefills a dialog. */
data class External(val sharedText: String?, val due: Boolean = false, val add: com.example.hisaabkitaab.data.repository.AddType? = null, val widgetSettings: Boolean = false)

private enum class Tab(val label: Int) { HOME(R.string.home), ACTIVITY(R.string.activity), WALLETS(R.string.wallets), INSIGHTS(R.string.insights) }

@Composable
fun AppShell(vm: LedgerViewModel, data: DataViewModel, lock: AppLock, capture: CaptureSettings, external: MutableStateFlow<External?>, prefs: UiPrefs, onboarded: Boolean, onOnboarded: () -> Unit, onDeleteAll: () -> Unit) {
    val all by vm.allCategories.collectAsStateWithLifecycle(); val owned by vm.overview.collectAsStateWithLifecycle()
    CompositionLocalProvider(LocalCategories provides remember(all) { all.associateBy { it.name } }, LocalCategoriesById provides remember(all) { all.associateBy { it.id } }, LocalAccountKinds provides remember(owned) { owned?.accounts.orEmpty().associate { it.name to it.kind } }) { Shell(vm, data, lock, capture, external, prefs, onboarded, onOnboarded, onDeleteAll) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Shell(vm: LedgerViewModel, data: DataViewModel, lock: AppLock, capture: CaptureSettings, external: MutableStateFlow<External?>, prefs: UiPrefs, onboarded: Boolean, onOnboarded: () -> Unit, onDeleteAll: () -> Unit) {
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { vm.refreshToday(); onPauseOrDispose { } }
    val overview by vm.overview.collectAsStateWithLifecycle()
    val rows by vm.activity.collectAsStateWithLifecycle()
    val budgets by vm.budgets.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val setUp = remember { booleanArrayOf(false) }
    // A reminder tapped during first launch is only a way in. It waits in Review, and setting up ends on Home.
    if (!onboarded) { setUp[0] = true; return SetupScreen(vm, data, prefs, capture) { external.value?.let { if (it.add == null && !it.due && it.sharedText == null && !it.widgetSettings) external.value = null }; onOnboarded() } }

    var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var fullForm by rememberSaveable { mutableStateOf(false) } // An alert opened with every field.
    var addingAccount by rememberSaveable { mutableStateOf(false) }
    var accountAt by rememberSaveable { mutableStateOf<String?>(null) } // The bank an account is being added for.
    var settings by rememberSaveable { mutableStateOf(false) }
    var settingsDestination by rememberSaveable { mutableStateOf<SettingsDestination?>(null) }
    val drafts by vm.drafts.collectAsStateWithLifecycle()
    var reviewing by rememberSaveable { mutableStateOf(false) }
    var draftId by rememberSaveable { mutableStateOf<String?>(null) }
    var regular by rememberSaveable { mutableStateOf(false) }
    var preset by remember { mutableStateOf<AddPreset?>(null) }
    var managing by rememberSaveable { mutableStateOf(false) }
    var paste by remember { mutableStateOf<String?>(null) }
    var pairing by remember { mutableStateOf<Pair<com.example.hisaabkitaab.data.local.CaptureDraftEntity, com.example.hisaabkitaab.data.local.CaptureDraftEntity>?>(null) }
    var reporting by remember { mutableStateOf<ReportedBalance?>(null) }
    LaunchedEffect(Unit) { if (setUp[0]) { setUp[0] = false; tab = Tab.HOME; settings = false; managing = false; regular = false; if (external.value == null) reviewing = false } }
    val request by external.collectAsStateWithLifecycle()
    LaunchedEffect(request, overview != null) { request?.let {
        managing = false; settings = false
        if (it.widgetSettings) {
            settingsDestination = SettingsDestination.WIDGET
            settings = true
            external.value = null
            return@LaunchedEffect
        }
        if (it.add != null) { // Wait for accounts, so the form does not open without any.
            val o = overview ?: return@LaunchedEffect
            if (o.accounts.none { a -> !a.archived }) addingAccount = true else { preset = AddPreset(it.add, null); draftId = null; adding = true }
            external.value = null; return@LaunchedEffect
        }
        if (it.due) regular = true else { reviewing = true; paste = it.sharedText }; external.value = null } }
    val context = LocalContext.current
    var caring by rememberSaveable { mutableStateOf(false) }; val careMissing = careNeeded(capture)
    if (caring) CareDialog(capture) { caring = false }
    var budgetEditor by remember { mutableStateOf<Pair<Boolean, BudgetProgress?>>(false to null) }
    var splitSummaryId by rememberSaveable { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf<ActivityRow?>(null) }
    var undoing by remember { mutableStateOf<ActivityRow?>(null) }
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val res = LocalResources.current
    val accounts = overview?.accounts?.filter { !it.archived }.orEmpty()
    val feel = haptics()
    fun saved(id: String, message: String = res.getString(R.string.saved)) {
        scope.launch {
            if (snack.say(message, res.getString(R.string.undo), duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed)
                vm.reverse(id) { r -> scope.launch { snack.say(res.getString(reverseText(r))) } }
        }
    }
    var bar by rememberSaveable { mutableStateOf(BarMode.NAV) }
    val pad = rememberSaveable(saver = Pad.Saver) { Pad() }
    val scale = remember { Tarazu() } // Kept here, so coming back to Home finds it at rest rather than filling up again.
    val homeList = rememberLazyListState()
    androidx.activity.compose.BackHandler(bar == BarMode.NAV && (reviewing || tab != Tab.HOME)) { if (reviewing) reviewing = false else tab = Tab.HOME }

    var editing by remember { mutableStateOf<EditableEntry?>(null) }
    var accountId by rememberSaveable { mutableStateOf<String?>(null) }
    val checks by vm.reconciliations.collectAsStateWithLifecycle()
    val allCategories by vm.allCategories.collectAsStateWithLifecycle()

    val events by vm.events.collectAsStateWithLifecycle()
    val trend by vm.trend.collectAsStateWithLifecycle()
    val eventLinks by vm.eventLinks.collectAsStateWithLifecycle()
    val review by vm.review.collectAsStateWithLifecycle()
    val toReview by vm.monthToReview.collectAsStateWithLifecycle()
    var closing by rememberSaveable { mutableStateOf(false) }
    var eventId by rememberSaveable { mutableStateOf<String?>(null) }
    var addingEvent by rememberSaveable { mutableStateOf(false) }
    val rules by vm.rules.collectAsStateWithLifecycle()
    var ruling by rememberSaveable { mutableStateOf(false) }
    NotificationSetupPrompt(
        prefs, capture, available = !settings && !managing && !reviewing && !adding && !addingAccount && request == null && bar == BarMode.NAV,
    ) {
        settingsDestination = SettingsDestination.CAPTURE
        settings = true
    }
    if (managing) return CategoriesScreen(vm) { managing = false }
    if (settings) return SettingsScreen(data, lock, capture, prefs, accounts, categories, { managing = true }, { settings = false; regular = true }, { settings = false; ruling = true }, onDeleteAll, settingsDestination) { settings = false; settingsDestination = null }
    val fileMessage by data.message.collectAsStateWithLifecycle()
    LaunchedEffect(fileMessage) {
        fileMessage?.let { message ->
            val text = if (message.arg == null) res.getString(message.text) else res.getString(message.text, message.arg)
            val file = message.share
            if (file == null) snack.say(text)
            else if (snack.say(text, res.getString(file.label), SnackbarDuration.Long) == SnackbarResult.ActionPerformed) {
                if (!shareFile(context, file)) snack.say(res.getString(R.string.err_share_file))
            }
            data.message.compareAndSet(message, null)
        }
    }


    val people by vm.people.collectAsStateWithLifecycle()
    var more by remember { mutableStateOf<MoreStart?>(null) }
    var personId by rememberSaveable { mutableStateOf<String?>(null) }
    /** The account an alert belongs to, worked out the same way everywhere. */
    fun own(d: com.example.hisaabkitaab.data.local.CaptureDraftEntity) = suggest(d, vm.matches.value[d.id] ?: com.example.hisaabkitaab.data.repository.DraftMatch(), accounts, rules).pick.accountId
    val openMore = { m: MoreStart ->
        if (accounts.isEmpty() && m.split == null) addingAccount = true
        else more = if (m.draft != null && m.accountId == null) m.copy(accountId = own(m.draft)) else m
    }
    fun splitExisting(id: String, draft: CaptureDraftEntity? = null, show: Boolean = false) {
        scope.launch {
            val payment = vm.splitPayment(id)
            if (payment == null) snack.say(res.getString(R.string.err_split_unavailable))
            else if (show) splitSummaryId = id
            else openMore(MoreStart(MoreKind.SPLIT, draft = draft, split = payment))
        }
    }
    fun splitFromReview(draft: CaptureDraftEntity, scheduled: DueItem?) {
        val suggestion = suggest(draft, vm.matches.value[draft.id] ?: DraftMatch(), accounts, rules)
        openMore(MoreStart(MoreKind.SPLIT, draft = draft, due = scheduled, amountMinor = draft.effectMinor?.let { -it },
            accountId = scheduled?.item?.accountId ?: suggestion.pick.accountId,
            categoryId = scheduled?.item?.categoryId ?: suggestion.categoryId))
    }

    val funds by vm.funds.collectAsStateWithLifecycle()
    val plan by vm.plan.collectAsStateWithLifecycle()
    var planning by rememberSaveable { mutableStateOf(false) }
    var fundId by rememberSaveable { mutableStateOf<String?>(null) }
    var addingFund by rememberSaveable { mutableStateOf(false) }
    val shownFund = funds.find { it.id == fundId }
    val shownPlan = plan

    val opened = overview?.accounts?.find { it.id == accountId }
    var brokerId by rememberSaveable { mutableStateOf<String?>(null) }
    val brokers by vm.brokers.collectAsStateWithLifecycle(); val shownBroker = brokers.find { it.id == brokerId }
    val shownPerson = people.find { it.id == personId }
    val due by vm.due.collectAsStateWithLifecycle()
    val pay = { d: DueItem -> if (accounts.isEmpty()) addingAccount = true else { preset = d.toPreset(); adding = true } }
    val shownEvent = events.find { it.id == eventId }
    val shownReview = review
    if (shownEvent != null) {
        EventScreen(vm, shownEvent, snack, { eventId = null }) { selected = it }
    } else if (accountId == null && !regular && closing && shownReview != null) {
        MonthReviewScreen(vm, shownReview, { closing = false }, { closing = false; reviewing = true }, { accountId = it }) { regular = true }
    } else if (ruling) {
        RulesScreen(vm, accounts, categories, funds, snack) { ruling = false }
    } else if (regular) {
        RecurringScreen(vm, accounts, categories, funds, snack, { regular = false }) { pay(it) }
    } else if (planning && shownPlan != null) {
        PlanScreen(vm, shownPlan, { regular = true }) { planning = false }
    } else if (shownFund != null) {
        val free = (overview?.liquid ?: 0) - funds.sumOf { it.balanceMinor }
        FundScreen(vm, shownFund, funds, free, snack, { fundId = null }, { selected = it }) { if (accounts.isEmpty()) addingAccount = true else { preset = it; adding = true } }
    } else if (shownPerson != null) {
        PersonScreen(vm, shownPerson, snack, { personId = null }, { selected = it }, { saved(it) }) { openMore(it) }
    } else if (shownBroker != null) {
        BrokerScreen(vm, shownBroker, accounts, snack, { brokerId = null }, { selected = it }) { saved(it) }
    } else if (opened != null) {
        AccountScreen(vm, opened, drafts?.size ?: 0, snack, { accountId = null }) { selected = it }
    } else {
        val home = tab == Tab.HOME && !reviewing
        val hiding = LocalHideAmounts.current
        val hiddenText = stringResource(R.string.hidden_amount)
        // The number pad belongs to the scale, so it always opens over Home and this month.
        val openPad = { reviewing = false; tab = Tab.HOME; vm.showToday(); bar = BarMode.PAD; scope.launch { homeList.animateScrollToItem(0) }; Unit }
        Box(Modifier.fillMaxSize()) {
            Scaffold(
                // What is behind the open menu cannot be used, so screen readers skip it too. Behind the number pad it stays, because the verdict is read out as the amount changes.
                modifier = if (bar != BarMode.MENU) Modifier else Modifier.clearAndSetSemantics { },
                topBar = { if (!home) ShopBar({ Text(stringResource(if (reviewing) R.string.review_inbox else tab.label), Modifier.semantics { heading() }) }, actions = {
                    IconButton({ reviewing = true }) { BadgedBox({ if (!drafts.isNullOrEmpty()) CompactText { Badge(containerColor = LocalAccents.current.onSign, contentColor = LocalAccents.current.sign) { Text("${drafts?.size}") } } }) { Icon(Icons.Outlined.Inbox, stringResource(R.string.review_inbox)) } }
                    IconButton({ settings = true }) { Icon(Icons.Outlined.Settings, stringResource(R.string.settings)) }
                }) },
                snackbarHost = { SnackbarHost(snack) { Snackbar(it, shape = RoundedCornerShape(16.dp)) } },
                bottomBar = { BarSpace() },
            ) { inner ->
                if (home) HomeScreen(vm, overview, scale, pad, bar == BarMode.PAD, homeList, inner.calculateBottomPadding(), allCategories, drafts?.size ?: 0, due, people, HomeActions(
                    regular = { regular = true }, care = if (careMissing) ({ caring = true }) else null, people = { tab = Tab.WALLETS },
                    hide = { prefs.setHideAmounts(!prefs.hideAmounts.value) }, inbox = { reviewing = true }, settings = { settingsDestination = null; settings = true }, wallets = { tab = Tab.WALLETS }, account = { accountId = it },
                    activity = { f -> vm.filter.value = f; tab = Tab.ACTIVITY },
                    backupDays = prefs.lastBackup.collectAsStateWithLifecycle().value.let { prefs.backupDue() }, backUp = { settings = true },
                    addAccount = { addingAccount = true }, open = { selected = it },
                                    ))
                else Box(Modifier.padding(inner)) {
                    if (reviewing) ReviewScreen(vm, capture, drafts.orEmpty(), accounts, rules, categories, people, due, capture.hidden.collectAsStateWithLifecycle().value, { capture.noteHidden(false) }, ReviewActions(
                        split = ::splitFromReview,
                        splitRecorded = { d, id -> splitExisting(id, draft = d) },
                        openCapture = { settingsDestination = SettingsDestination.CAPTURE; settings = true },
                        review = { if (accounts.isEmpty()) addingAccount = true else { draftId = it.id; preset = null; adding = true } },
                        ignore = { d -> vm.ignoreDraft(d.id) { ok -> ReviewNotifier.cancel(context, d.id)
                            if (ok) scope.launch { if (snack.say(res.getString(R.string.ignored_done), res.getString(R.string.undo), SnackbarDuration.Long) == SnackbarResult.ActionPerformed) vm.unignoreDraft(d.id) } } },
                        addAccount = { accountAt = it; addingAccount = true },
                        settle = { d, p -> openMore(MoreStart(if (d.direction == Direction.CREDIT) MoreKind.GOT_BACK else MoreKind.PAID_BACK, p, draft = d)) },
                        due = { d, x -> if (accounts.isEmpty()) addingAccount = true else { draftId = d.id; preset = x.toPreset(); adding = true } },
                        link = { d, e -> vm.linkDraft(d.id, e.id) { ok -> if (ok) { ReviewNotifier.cancel(context, d.id); scope.launch { if (snack.say(res.getString(R.string.linked), res.getString(R.string.undo), SnackbarDuration.Long) == SnackbarResult.ActionPerformed) vm.unlinkDraft(d.id) } } } },
                        merge = { d, t -> vm.mergeDraft(d.id, t.id) { ok -> if (ok) { ReviewNotifier.cancel(context, d.id); scope.launch { if (snack.say(res.getString(R.string.merged), res.getString(R.string.undo), SnackbarDuration.Long) == SnackbarResult.ActionPerformed) vm.unlinkDraft(d.id) } } } },
                        pair = { a, b -> pairing = a to b }, refund = { d, entry -> scope.launch { val t = entry?.let { vm.refundTarget(it) }; openMore(MoreStart(MoreKind.REFUND, refund = t?.takeIf { it.remaining > 0 }, draft = d)) } },
                        cancelOut = { a, b -> vm.cancelOut(a.id, b.id) { ok -> if (ok) { ReviewNotifier.cancel(context, a.id); ReviewNotifier.cancel(context, b.id); scope.launch { snack.say(res.getString(R.string.cleared_both)) } } } },
                        cash = { d -> val own = own(d); val cash = accounts.firstOrNull { it.kind == com.example.hisaabkitaab.domain.ledger.AccountKind.CASH }?.id; val put = d.direction == Direction.CREDIT
                            draftId = d.id; preset = AddPreset(AddType.TRANSFER, null, accountId = if (put) cash else own, toAccountId = if (put) own else cash); adding = true },
                        record = { d, account, category -> val income = d.direction == Direction.CREDIT
                            vm.save(AddForm(if (income) AddType.INCOME else AddType.EXPENSE, d.amountMinor!!, account, null, category, d.merchant.orEmpty(), java.time.LocalDate.ofEpochDay(d.epochDay), "draft:${d.id}", d.id)) { r ->
                                if (r is CommandResult.Success) { feel.done(); ReviewNotifier.cancel(context, d.id); saved(r.entryId) } else { feel.refused(); scope.launch { snack.say(res.getString(failure(r))) } } } },
                        card = { d, card -> draftId = d.id; preset = AddPreset(AddType.TRANSFER, null, accountId = own(d), toAccountId = card); adding = true },
                        manual = { if (accounts.isEmpty()) addingAccount = true else { preset = null; draftId = null; adding = true } },
                        balance = { reporting = it }, paste = { paste = "" }))
                    else when (tab) {
                        Tab.HOME -> Unit
                        Tab.ACTIVITY -> ActivityScreen(vm, rows, overview?.accounts.orEmpty(), allCategories, { if (accounts.isEmpty()) addingAccount = true else { preset = null; draftId = null; adding = true } }) { selected = it }
                        Tab.WALLETS -> WalletsScreen(vm, plan, { brokerId = it }, overview, checks, people, { personId = it }, funds, { fundId = it }, { addingFund = true }, { accountId = it }) { addingAccount = true }
                        Tab.INSIGHTS -> InsightsScreen(vm, data, overview, budgets, trend, events, allCategories, { f -> vm.filter.value = f; tab = Tab.ACTIVITY }, { if (accounts.isEmpty()) addingAccount = true else { preset = null; draftId = null; adding = true } }, if (plan != null) ({ planning = true }) else null, { closing = true }, { eventId = it }, { addingEvent = true }) { budgetEditor = true to it }
                    }
                }
            }
            val categoryUse by vm.categoryUse.collectAsStateWithLifecycle(); var choosingCategory by rememberSaveable { mutableStateOf(false) }
            val favourites by prefs.favourites.collectAsStateWithLifecycle()
            val current = plan
            // Worked out by the same planner as the rest of the app, so what is shown is what recording it gives.
            val preview = remember(bar, pad.minor, pad.type, pad.accountId, pad.categoryId, pad.epochDay, budgets, current, categoryUse, favourites) { if (bar != BarMode.PAD) null else {
                val income = pad.type == AddType.INCOME; val overall = budgets.find { it.scope == com.example.hisaabkitaab.data.local.BudgetEntity.OVERALL }
                val inMonth = overview?.period?.let { java.time.LocalDate.ofEpochDay(pad.epochDay) in it } != false
                val x = com.example.hisaabkitaab.domain.budget.PurchaseSimulator.preview(overview?.totals?.income ?: 0, overview?.totals?.spending ?: 0, pad.minor, income, accounts.find { it.id == pad.accountId }?.kind == com.example.hisaabkitaab.domain.ledger.AccountKind.CREDIT_CARD,
                    overall?.takeIf { inMonth }?.let { it.limitMinor - it.spentMinor }, current?.inputs?.let { i -> if (inMonth) i else i.copy(budgetRemaining = null) }, java.time.LocalDate.now(), current?.lastDay?.let(java.time.LocalDate::ofEpochDay))
                val parent = categories.find { it.id == pad.categoryId }?.parentId
                // The closest budget speaks first: this category, then its group, then everything.
                val over = if (income || !inMonth) null else listOfNotNull(budgets.find { it.scope == pad.categoryId }, budgets.find { it.scope == parent }, overall).firstOrNull { it.spentMinor + pad.minor > it.limitMinor }?.let { it.name to it.spentMinor + pad.minor - it.limitMinor }
                PadPreview(x.budgetLeft.takeIf { !income }, over, favourites, categoryUse)
            } }
            val lastFrom by vm.lastPaidFrom.collectAsStateWithLifecycle(); val lastInto by vm.lastPaidInto.collectAsStateWithLifecycle()
            // Starts from the account and category used last for this side. Both are on screen and one tap to change.
            fun begin(t: AddType) {
                val direction = if (t == AddType.INCOME) CategoryDirection.INCOME else CategoryDirection.EXPENSE
                val fits = accounts.filter { t != AddType.INCOME || it.kind.isLiquid }; val last = if (t == AddType.INCOME) lastInto else lastFrom
                if (fits.isEmpty()) { bar = BarMode.NAV; addingAccount = true; return }
                val account = (fits.find { it.id == last } ?: fits.first()).id; val options = categories.filter { it.direction == direction }
                val category = usualOther(t == AddType.INCOME, options) ?: options.firstOrNull()?.id // Nothing to choose before typing.
                pad.start(t, account, category); openPad()
            }
            if (choosingCategory) { val way = if (pad.type == AddType.INCOME) CategoryDirection.INCOME else CategoryDirection.EXPENSE
                NameDialog(R.string.custom_category, "", { choosingCategory = false }, { n -> allCategories.any { it.direction == way && it.name.equals(n.trim(), true) } }) { n -> vm.addCategory(n, way, null) { pad.created = it; pad.categoryId = it } } }
            // A stray Back does not lose what was typed.
            val closeBar = { val lost = bar == BarMode.PAD && pad.editing == null && pad.minor > 0; bar = BarMode.NAV
                if (lost) scope.launch { if (snack.say(res.getString(R.string.not_saved), res.getString(R.string.bring_back), SnackbarDuration.Short) == SnackbarResult.ActionPerformed) openPad() }; Unit }
            fun chosen(t: AddType) { if (t == AddType.TRANSFER) { bar = BarMode.NAV; preset = AddPreset(t, null); draftId = null; adding = true } else begin(t) }
            if (bar == BarMode.MENU) AddMenu({ bar = BarMode.NAV }, ::chosen) { k -> bar = BarMode.NAV; openMore(MoreStart(k)) }
            AddBar(if (bar == BarMode.MENU) BarMode.NAV else bar, pad, tab.ordinal.takeIf { !reviewing }, { tab = Tab.entries[it]; reviewing = false }, { if (accounts.isEmpty()) addingAccount = true else bar = BarMode.MENU }, closeBar, accounts, categories, preview, { prefs.toggleFavourite(it) },
                onDetails = { preset = AddPreset(pad.type, null, amountMinor = pad.minor.takeIf { it > 0 }, accountId = pad.accountId, categoryId = pad.categoryId, epochDay = pad.epochDay, title = pad.note.takeIf { it.isNotBlank() }, details = true); draftId = null; bar = BarMode.NAV; adding = true },
                onCategories = { choosingCategory = true },
                onSave = {
                    val typed = pad.parsed; val account = pad.accountId; val category = pad.categoryId; val editingId = pad.editing
                    if (typed is Money.ParseResult.Invalid) feel.refused()
                    if (typed is Money.ParseResult.Invalid) pad.error = if (pad.text.all { it == '0' || it == '.' }) R.string.err_amount_empty else amountError(typed.reason)
                    else if (typed is Money.ParseResult.Ok && !pad.saving) {
                        pad.saving = true; pad.error = null
                        val name = categories.find { it.id == category }?.name.orEmpty(); val what = pad.note.trim()
                        val amount = if (hiding) hiddenText else formatPkr(typed.minor)
                        val done: (CommandResult) -> Unit = { r ->
                            if (r is CommandResult.Success) feel.done() else feel.refused()
                            if (r is CommandResult.Success && editingId == null && pad.another) pad.next(typed.minor)
                            else if (r is CommandResult.Success) {
                                // An entry for another month never reaches this scale, so there is nothing to wait for.
                                pad.savedId = r.entryId.takeIf { editingId != null || java.time.LocalDate.ofEpochDay(pad.epochDay) in vm.period.value }; pad.saving = false; bar = BarMode.NAV
                                if (editingId == null) saved(r.entryId, if (pad.type == AddType.INCOME) res.getString(R.string.received_amount, amount) else res.getString(R.string.amount_added, what.ifEmpty { name }, amount)) else scope.launch { snack.say(res.getString(R.string.updated)) }
                            } else { pad.saving = false; pad.error = failure(r) }
                        }
                        if (editingId == null) vm.save(AddForm(pad.type, typed.minor, account.orEmpty(), null, category, pad.note, java.time.LocalDate.ofEpochDay(pad.epochDay), pad.key), done)
                        else vm.changeAmount(editingId, typed.minor, pad.key, funds, eventLinks, done)
                    }
                })
        }
    }
    pairing?.let { (a, b) -> OwnTransferDialog(vm, a, b, accounts, rules, { pairing = null }) { id -> pairing = null; ReviewNotifier.cancel(context, a.id); ReviewNotifier.cancel(context, b.id); saved(id) } }
    reporting?.let { x -> ReportedBalanceDialog(vm, x, accounts, drafts.orEmpty(), { d, account -> draftId = d.id; preset = AddPreset(if (d.direction == Direction.CREDIT) AddType.INCOME else AddType.EXPENSE, null, accountId = account); adding = true }) { reporting = null } }
    paste?.let { initial ->
        PasteDialog(initial, { paste = null }) { text ->
            paste = null
            vm.readAlert(text) { r -> if (r !is CaptureResult.Drafted) scope.launch {
                if (r is CaptureResult.Ignored) { if (snack.say(res.getString(ignoredText(r.reason)), res.getString(R.string.add_by_hand), SnackbarDuration.Long) == SnackbarResult.ActionPerformed) { if (accounts.isEmpty()) addingAccount = true else { preset = null; draftId = null; adding = true } } }
                else snack.say(res.getString(R.string.alert_seen)) } }
        }
    }
    val draft = draftId?.let { id -> drafts?.find { it.id == id } }
    val done = { adding = false; draftId = null; preset = null; fullForm = false }
    val clear = draft?.takeIf { preset == null && !fullForm && it.amountMinor != null && it.direction != null && /* A fund changes what the entry is. */ suggest(it, DraftMatch(), accounts, rules).rule[RuleField.FUND] == null }
    if (adding && clear != null) ReviewSheet(vm, clear, accounts, categories, rules, { done() }, { k -> openMore(MoreStart(k, draft = clear)); done() },
        { start -> openMore(start); done() },
        { val out = clear.direction == Direction.DEBIT; preset = AddPreset(AddType.TRANSFER, null, accountId = own(clear).takeIf { out }, toAccountId = own(clear).takeIf { !out }) }, { fullForm = true }, { accountAt = clear.bank?.name; done(); addingAccount = true }) { id -> ReviewNotifier.cancel(context, clear.id); done(); saved(id) }
    else if (adding && (draftId == null || draft != null)) AddSheet(vm, accounts, categories, draft, null, funds, preset, rules, events, null, { k -> openMore(MoreStart(k, draft = draft)); done() }, { done() }, onAccount = { done(); addingAccount = true }, onSplitDue = { start -> openMore(start); done() }) { id ->
        draftId?.let { ReviewNotifier.cancel(context, it) }
        done()
        saved(id)
    }
    more?.let { m -> MoreSheet(vm, m, accounts, if (m.split != null) allCategories else categories, people, funds, events, { more = null; m.split?.takeIf { it.isSplit && m.draft == null }?.let { splitSummaryId = it.entryId } }) { id ->
        m.draft?.let { ReviewNotifier.cancel(context, it.id) }
        more = null
        if (m.kind == MoreKind.SPLIT) {
            splitSummaryId = id
            if (m.split == null) saved(id)
        } else saved(id)
    } }
    splitSummaryId?.let { id ->
        SplitSummarySheet(vm, data, id, accounts, drafts.orEmpty(), { splitSummaryId = null }) { payment ->
            splitSummaryId = null
            openMore(MoreStart(MoreKind.SPLIT, split = payment))
        }
    }
    if (addingEvent) EventEditor(vm, null) { addingEvent = false }
    if (addingFund) FundEditor(vm, null) { addingFund = false }
    if (budgetEditor.first) BudgetDialog(vm, categories, budgetEditor.second) { budgetEditor = false to null }
    if (addingAccount) ModalBottomSheet({ addingAccount = false; accountAt = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        AccountForm(vm, { addingAccount = false; accountAt = null }, Modifier.staysInside().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp), at = accountAt) { addingAccount = false; accountAt = null; settings = true }
    }
    editing?.let { e -> AddSheet(vm, accounts, allCategories.filter { !it.archived || it.id == e.categoryId || it.id == e.feeCategoryId }, null, e, funds, null, emptyList(), events, eventLinks[e.logicalEventId], {}, { editing = null }) {
        editing = null; scope.launch { snack.say(res.getString(R.string.updated)) } } }
    selected?.let { r ->
        fun shut() { selected = null }
        EntrySheet(vm, r, funds, events, eventLinks, allCategories, EntryActions(edit = { shut(); editing = it }, reverse = { shut(); undoing = r }, refund = { shut(); openMore(MoreStart(MoreKind.REFUND, refund = it)) }, close = ::shut,
            split = { shut(); splitExisting(r.id, show = r.type == EntryType.SHARED_EXPENSE) },
            // The amount is changed on the scale, wherever the payment was opened from.
            amount = { e, title -> shut(); accountId = null; personId = null; fundId = null; brokerId = null; eventId = null; reviewing = false; tab = Tab.HOME; vm.period.value = com.example.hisaabkitaab.core.time.Period.monthly(java.time.LocalDate.ofEpochDay(e.epochDay), prefs.startDay.value); pad.edit(e, title); bar = BarMode.PAD; scope.launch { homeList.animateScrollToItem(0) } },
            changed = { x -> shut(); scope.launch { snack.say(res.getString(if (x is CommandResult.Success) R.string.updated else failure(x))) } }))
    }
    undoing?.let { r ->
        val checked by produceState(false, r.id) { value = vm.touchesReconciled(r.id) }
        ReverseDialog({ undoing = null }, checked) { vm.reverse(r.id) { x -> scope.launch { snack.say(res.getString(reverseText(x))) } }; undoing = null }
    }
}

@Composable
private fun ReverseDialog(onCancel: () -> Unit, reconciled: Boolean = false, onReverse: () -> Unit) = AlertDialog(onCancel, { TextButton(onReverse) { Text(stringResource(R.string.reverse)) } },
    dismissButton = { TextButton(onCancel) { Text(stringResource(R.string.cancel)) } }, title = { Text(stringResource(R.string.reverse_title)) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.reverse_help))
            if (reconciled) Text(stringResource(R.string.reconciled_warning), color = MaterialTheme.colorScheme.error)
        }
    })

/** Shows a message now. Without this it would wait behind an earlier one, which with Undo lasts ten seconds. */
private suspend fun SnackbarHostState.say(message: String, action: String? = null, duration: SnackbarDuration = SnackbarDuration.Short): SnackbarResult {
    currentSnackbarData?.dismiss()
    return showSnackbar(message, action, duration = duration)
}

private fun reverseText(r: CommandResult) = when (r) { is CommandResult.Success -> R.string.reversed; is CommandResult.Dependent -> R.string.err_dependent; else -> R.string.err_reverse }

/** Fixed-height bars cannot grow, so their text stops at 1.3x; screen content still scales fully. */
@Composable
internal fun CompactText(content: @Composable () -> Unit) {
    val d = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale.coerceAtMost(1.3f)), content = content)
}

/** Why a message was not used, so the user knows whether anything is missing. */
private fun ignoredText(r: com.example.hisaabkitaab.domain.capture.IgnoreReason) = when (r) {
    com.example.hisaabkitaab.domain.capture.IgnoreReason.OTP -> R.string.ignored_otp; com.example.hisaabkitaab.domain.capture.IgnoreReason.FAILED -> R.string.ignored_failed
    com.example.hisaabkitaab.domain.capture.IgnoreReason.PENDING, com.example.hisaabkitaab.domain.capture.IgnoreReason.REQUEST -> R.string.ignored_waiting
    else -> R.string.alert_ignored }
