package com.example.hisaabkitaab.feature

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.core.ui.LocalAccents
import com.example.hisaabkitaab.data.local.*
import com.example.hisaabkitaab.data.repository.*
import com.example.hisaabkitaab.domain.capture.AccountQuestion
import com.example.hisaabkitaab.domain.capture.Direction
import com.example.hisaabkitaab.domain.ledger.EntryType
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

/** What a payment is filed under until something better is known, so nobody has to stop and choose. */
fun usualOther(income: Boolean, categories: List<CategoryEntity>): String? = (if (income) "income.other" else "other").takeIf { id -> categories.any { it.id == id && !it.archived } }

/** "today at 2:41 PM", "on 23 Dec" */
@Composable
private fun whenText(day: Long, clock: java.time.LocalTime?): String {
    val d = when (LocalDate.now().toEpochDay() - day) { 0L -> stringResource(R.string.when_today); 1L -> stringResource(R.string.when_yesterday); else -> stringResource(R.string.when_on, shortDay(day)) }
    return if (clock == null) d else stringResource(R.string.when_at, d, clockText(clock))
}

/** Who, how much and when, at the head of a payment. */
@Composable
private fun Hero(face: @Composable () -> Unit, name: String, sign: String, minor: Long, moneyIn: Boolean, line: String, onAmount: (() -> Unit)? = null) = Column(Modifier.fillMaxWidth().padding(bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    face(); Spacer(Modifier.height(10.dp))
    Text(name, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    val edit = stringResource(R.string.edit_amount); val shown = money(minor)
    Row(Modifier.clip(RoundedCornerShape(12.dp)).then(if (onAmount != null) Modifier.clickableRow(onAmount) else Modifier).padding(horizontal = 10.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        Text(buildAnnotatedString { withStyle(SpanStyle(fontSize = .5.em)) { append(sign + "Rs. ") }; append(shown.removePrefix("Rs. ")) }, fontSize = 38.sp, lineHeight = 46.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.02).em, color = if (moneyIn) LocalAccents.current.income else MaterialTheme.colorScheme.onSurface, style = LocalTextStyle.current.merge(Tabular))
        if (onAmount != null) Icon(Icons.Outlined.Edit, edit, Modifier.size(18.dp), MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Text(line, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Group(content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainerLowest), content = content)

/** One fact on one line: what it is on the left, what it says on the right. An arrow where it can be changed. */
@Composable
private fun Fact(label: String, value: String, first: Boolean = false, warn: Boolean = false, quiet: Boolean = false, leading: (@Composable () -> Unit)? = null, onClick: (() -> Unit)? = null) {
    if (!first) HorizontalDivider(Modifier.padding(start = 16.dp), color = LocalAccents.current.rule)
    Row(Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickableRow(onClick) else Modifier).semantics(mergeDescendants = true) { }.heightIn(min = 54.dp).padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.weight(1f), Arrangement.spacedBy(8.dp, Alignment.End), Alignment.CenterVertically) { leading?.invoke()
            Text(value, Modifier.weight(1f, false), style = MaterialTheme.typography.bodyLarge, fontWeight = if (quiet) FontWeight.Normal else FontWeight.Medium, textAlign = TextAlign.End, color = if (warn) MaterialTheme.colorScheme.error else if (quiet) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface) }
        if (onClick != null) Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(20.dp), MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The main button of a payment. */
@Composable
fun GoButton(text: String, enabled: Boolean = true, height: androidx.compose.ui.unit.Dp = 56.dp, onClick: () -> Unit) { val a = LocalAccents.current; val touch = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Button(onClick, Modifier.fillMaxWidth().gives(touch).heightIn(min = height), enabled, RoundedCornerShape(18.dp), ButtonDefaults.buttonColors(a.go, a.onGo), interactionSource = touch) { Text(text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold) } }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PaymentSheet(close: () -> Unit, content: @Composable ColumnScope.() -> Unit) = ModalBottomSheet(close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = MaterialTheme.colorScheme.background) {
    Column(Modifier.staysInside().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp), content = content) }

/** What the user can do with a recorded payment. */
class EntryActions(val edit: (EditableEntry) -> Unit, val amount: (EditableEntry, String) -> Unit, val reverse: (Boolean) -> Unit, val refund: (RefundTarget) -> Unit, val changed: (CommandResult) -> Unit, val split: () -> Unit, val close: () -> Unit)

/** A recorded payment and everything about it, in place of a row of buttons and a dialog. */
@Composable
fun EntrySheet(vm: LedgerViewModel, r: ActivityRow, funds: List<FundBalance>, events: List<EventTotal>, links: Map<String, String>, categories: List<CategoryEntity>, act: EntryActions) {
    // Loaded together, so a warning is on screen before anything can be tapped.
    val detail by produceState<Pair<EditableEntry?, Boolean>?>(null, r.id) { value = vm.editable(r.id) to vm.touchesReconciled(r.id) }
    val refund by produceState<RefundTarget?>(null, r.id) { value = vm.refundTarget(r.id) }
    val alerts by produceState(emptyList<CaptureDraftEntity>(), r.logicalEventId) { value = vm.linkedAlerts(r.logicalEventId) }
    val receipt = rememberReceipt(vm, r.logicalEventId); val use by vm.categoryUse.collectAsStateWithLifecycle()
    var filing by rememberSaveable { mutableStateOf(false) }; var grouping by remember { mutableStateOf(false) }
    val moneyIn = r.type == EntryType.INCOME || r.type == EntryType.REFUND; val e = detail?.first; val plain = r.type == EntryType.EXPENSE || r.type == EntryType.INCOME
    val name = r.title.ifBlank { meaningful(r) ?: plainName(r) }
    if (filing && e != null) CategorySheet(vm, categories, if (e.type == AddType.INCOME) CategoryDirection.INCOME else CategoryDirection.EXPENSE, e.categoryId, use, { filing = false }) { id -> filing = false; if (id != e.categoryId) vm.changeCategory(e.id, id, funds, links) { act.changed(it) } }
    PaymentSheet(act.close) {
        Hero({ EntryFace(r, 60.dp) }, name, signOf(r), r.amountMinor, moneyIn, (if (r.type == EntryType.INCOME) stringResource(R.string.income) else if (r.type == EntryType.EXPENSE) stringResource(R.string.paid) else typeLabel(r.type)) + " " + whenText(r.epochDay, r.clock()),
            if (e != null && plain && detail?.second == false) ({ act.amount(e, name) }) else null)
        if (detail != null) Row(Modifier.fillMaxWidth().padding(bottom = 14.dp).height(IntrinsicSize.Min), Arrangement.spacedBy(10.dp)) {
            if (e != null) Act(Icons.Outlined.Edit, R.string.edit, Modifier.weight(1f)) { act.edit(e) }
            Act(Icons.AutoMirrored.Outlined.ReceiptLong, R.string.receipt, Modifier.weight(1f)) { receipt.pick() }
            Act(Icons.AutoMirrored.Outlined.Undo, R.string.reverse, Modifier.weight(1f), true) { act.reverse(detail?.second == true) }
        }
        if (detail?.second == true) Text(stringResource(R.string.reconciled_warning), Modifier.padding(bottom = 12.dp), color = MaterialTheme.colorScheme.error)
        Group {
            val places = r.accountNames?.split(" → ").orEmpty(); val kinds = LocalAccountKinds.current; var first = true
            @Composable fun fact(label: String, value: String, quiet: Boolean = false, leading: (@Composable () -> Unit)? = null, onClick: (() -> Unit)? = null) { Fact(label, value, first, quiet = quiet, leading = leading, onClick = onClick); first = false }
            places.forEachIndexed { i, p -> fact(stringResource(if (places.size > 1 && i > 0 || places.size == 1 && r.ownNet > 0) R.string.fact_into else R.string.fact_from), p, leading = kinds[p]?.let { k -> { InstitutionIcon(p, k, 26.dp) } }) }
            r.people?.let { fact(stringResource(R.string.fact_with), it) }
            r.categoryName?.let { c -> fact(stringResource(R.string.category), c, onClick = if (e != null && plain) ({ filing = true }) else null) }
            e?.let { x -> funds.find { it.id == x.fundId }?.let { fact(stringResource(R.string.fact_fund), it.name) }; if (x.feeMinor > 0) fact(stringResource(R.string.fact_fee), money(x.feeMinor)) }
            refund?.let { t -> if (r.type == EntryType.SHARED_EXPENSE) fact(stringResource(R.string.fact_share), money(t.spentMinor)); if (t.refundedMinor > 0) fact(stringResource(R.string.fact_refunded), money(t.refundedMinor)) }
            val live = events.filter { !it.archived || it.id == links[r.logicalEventId] }
            if (r.type in EVENT_TYPES && live.isNotEmpty()) Box { val none = stringResource(R.string.none); val on = live.find { it.id == links[r.logicalEventId] }
                Column { fact(stringResource(R.string.event), on?.name ?: none, quiet = on == null) { grouping = true } }
                DropdownMenu(grouping, { grouping = false }) { (listOf<EventTotal?>(null) + live).forEach { x -> DropdownMenuItem({ Text(x?.name ?: none) }, { vm.setEvent(r.logicalEventId, x?.id); grouping = false }) } } }
            if (r.notes.isNotBlank() || e != null) fact(stringResource(R.string.notes), r.notes.ifBlank { stringResource(R.string.add) }, quiet = r.notes.isBlank(), onClick = e?.let { x -> { act.edit(x) } })
            if (first) fact(stringResource(R.string.fact_kind), typeLabel(r.type))
        }
        if (r.type == EntryType.SHARED_EXPENSE || r.type == EntryType.EXPENSE && e != null) {
            FilledTonalButton(act.split, Modifier.fillMaxWidth().padding(top = 10.dp).heightIn(min = 48.dp)) {
                Text(stringResource(if (r.type == EntryType.SHARED_EXPENSE) R.string.split_view else R.string.split_convert))
            }
        }
        if (receipt.failed || receipt.image != null) Column(Modifier.padding(top = 14.dp)) { ReceiptPicture(receipt) }
        val soft = MaterialTheme.colorScheme.onSurfaceVariant
        if (e != null && e.version > 1) Text(pluralStringResource(R.plurals.times_edited, e.version - 1, e.version - 1), Modifier.padding(start = 16.dp, top = 10.dp), style = MaterialTheme.typography.bodyMedium, color = soft)
        alerts.forEach { d -> Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) { Text(stringResource(R.string.linked_alert, alertTime(d)), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = soft); TextButton({ vm.unlinkDraft(d.id); act.close() }) { Text(stringResource(R.string.unlink_alert)) } } }
        refund?.takeIf { it.remaining > 0 }?.let { t -> TextButton({ act.refund(t) }, Modifier.fillMaxWidth().padding(top = 6.dp).heightIn(min = 48.dp)) { Text(stringResource(R.string.add_refund), fontWeight = FontWeight.SemiBold) } }
    }
}

@Composable
private fun Act(icon: ImageVector, label: Int, modifier: Modifier, strong: Boolean = false, onClick: () -> Unit) { val a = LocalAccents.current; val ink = if (strong) a.spending else MaterialTheme.colorScheme.onSurface
    Column(modifier.fillMaxHeight().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerLowest).clickableRow(onClick).heightIn(min = 68.dp).padding(vertical = 12.dp, horizontal = 4.dp), Arrangement.spacedBy(5.dp), Alignment.CenterHorizontally) {
        Icon(icon, null, Modifier.size(24.dp), if (strong) a.spending else a.go); Text(stringResource(label), color = ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center) } }

/**
 * An alert that is clear about its amount and direction, ready to be saved as it is. The account and category are filled in, and either
 * is one tap away. When the account is in doubt it is asked for. Anything unusual, such as a refund, is behind one line at the end.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewSheet(vm: LedgerViewModel, d: CaptureDraftEntity, accounts: List<AccountBalance>, categories: List<CategoryEntity>, rules: List<RuleEntity>, close: () -> Unit, onMore: (MoreKind) -> Unit, onSplit: (MoreStart) -> Unit, onTransfer: () -> Unit, onDetails: () -> Unit, onAccount: () -> Unit, onSaved: (String) -> Unit) {
    val income = d.direction == Direction.CREDIT; val matches by vm.matches.collectAsStateWithLifecycle(); val every by vm.allCategories.collectAsStateWithLifecycle(); val use by vm.categoryUse.collectAsStateWithLifecycle()
    val s = remember(d, matches, accounts, rules) { suggest(d, matches[d.id] ?: DraftMatch(), accounts, rules) }
    // What is picked here always wins over a suggestion that arrives later.
    var chosenAccount by rememberSaveable { mutableStateOf<String?>(null) }; var chosenCategory by rememberSaveable { mutableStateOf<String?>(null) }; var note by rememberSaveable { mutableStateOf("") }; var day by rememberSaveable { mutableLongStateOf(d.epochDay) }
    val key = rememberSaveable { UUID.randomUUID().toString() }
    var choosing by remember { mutableStateOf(false) }; var filing by rememberSaveable { mutableStateOf(false) }; var noting by rememberSaveable { mutableStateOf(false) }; var unusual by rememberSaveable { mutableStateOf(false) }
    var keepCategory by rememberSaveable { mutableStateOf(false) }; var keepAccount by rememberSaveable { mutableStateOf(false) }
    var tried by rememberSaveable { mutableStateOf(false) }; var saving by remember { mutableStateOf(false) }; var error by remember { mutableStateOf<Int?>(null) }
    val usable = accounts.filter { !income || it.kind.isLiquid }; val account = usable.find { it.id == (chosenAccount ?: s.pick.accountId) }
    val direction = if (income) CategoryDirection.INCOME else CategoryDirection.EXPENSE; val fits = categories.filter { it.direction == direction }
    val category = fits.find { it.id == chosenCategory } ?: fits.find { it.id == s.categoryId } ?: fits.find { it.id == usualOther(income, fits) }
    val title = s.rule[RuleField.TITLE] ?: d.party().orEmpty()
    if (filing) CategorySheet(vm, every, direction, category?.id, use, { filing = false }) { chosenCategory = it; filing = false }
    if (noting) NameDialog(R.string.notes, note, { noting = false }) { note = it.trim(); noting = false }
    PaymentSheet(close) {
        val clock = d.occurredAt?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalTime() }
        Hero({ SourceIcon(d.bank, d.source.takeIf { d.channel == Channel.NOTIFICATION }, 60.dp) }, title.ifEmpty { d.bank?.name ?: stringResource(if (income) R.string.money_received else R.string.expense) }, if (income) "+" else "−", d.amountMinor ?: 0, income,
            stringResource(if (income) R.string.income else R.string.paid) + " " + whenText(day, clock.takeIf { day == d.epochDay }))
        var refusals by remember { mutableIntStateOf(0) }
        Group {
            Box(Modifier.shakes(refusals)) { Column { Fact(stringResource(if (income) R.string.fact_into else R.string.fact_from), account?.name ?: stringResource(R.string.choose), true, warn = account == null, leading = account?.let { a -> { InstitutionIcon(a.name, a.kind, 26.dp) } }) { choosing = true } }
                DropdownMenu(choosing, { choosing = false }) { usable.forEach { a -> DropdownMenuItem({ Text(a.name) }, { chosenAccount = a.id; choosing = false }, leadingIcon = { InstitutionIcon(a.name, a.kind, 26.dp) }) }
                    DropdownMenuItem({ Text(stringResource(R.string.add_account), color = MaterialTheme.colorScheme.primary) }, { choosing = false; onAccount() }, leadingIcon = { Icon(Icons.Outlined.Add, null) }) } }
            Fact(stringResource(R.string.category), category?.name ?: stringResource(R.string.choose), warn = category == null, leading = category?.let { c -> { Icon(categoryIcon(c), null, Modifier.size(20.dp)) } }) { filing = true }
        }
        if (account == null) Text(d.bank?.let { stringResource(if (s.pick.question == AccountQuestion.NONE) R.string.no_bank_account else R.string.which_bank_account, it.name) } ?: stringResource(R.string.which_account), Modifier.padding(start = 16.dp, top = 8.dp), color = if (tried) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
        val quick = remember(fits, use, category?.id == null) { fits.sortedWith(compareByDescending<CategoryEntity> { it.id == category?.id }.thenByDescending { it.id == usualOther(income, fits) }.thenByDescending { use[it.id] ?: 0L }).take(6) }
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp).horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { (if (category != null && quick.none { it.id == category.id }) listOf(category) + quick else quick).forEach { c -> CategoryChip(c, c.id == category?.id, MaterialTheme.colorScheme.surfaceContainerLowest) { chosenCategory = c.id } } }
        Group {
            Box { DateButton(stringResource(R.string.date), day, face = { open -> Fact(stringResource(R.string.date), dayLabel(day), true, onClick = open) }) { day = it } }
            Fact(stringResource(R.string.notes), note.ifBlank { stringResource(R.string.add) }, quiet = note.isBlank()) { noting = true }
            d.feeMinor?.let { Fact(stringResource(R.string.fact_fee), stringResource(R.string.not_included, money(it)), quiet = true) }
        }
        // Asked only after something was changed by hand, so an ordinary payment stays a single tap.
        val from = d.merchant?.takeIf { RuleEngine.normalize(it).isNotEmpty() }; val offerCategory = from != null && category != null && chosenCategory != null && category.id != s.rule[RuleField.CATEGORY]; val offerAccount = d.accountHint != null && account != null && chosenAccount != null && account.id != s.rule[RuleField.ACCOUNT]
        if (offerCategory) Keep(stringResource(R.string.remember_category, category!!.name, title.ifBlank { from!! }), keepCategory) { keepCategory = it }
        if (offerAccount) Keep(stringResource(R.string.remember_account, account!!.name, d.accountHint!!), keepAccount) { keepAccount = it }
        Column(Modifier.padding(top = 10.dp)) { EntryNotes(account, if (income) null else d.amountMinor, day) }
        error?.let { Text(stringResource(it), Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.error) }
        Spacer(Modifier.height(10.dp))
        GoButton(stringResource(R.string.save), !saving) { tried = true; error = null; if (account == null) refusals++
            if (account != null && category != null && !saving) { saving = true; val now = System.currentTimeMillis()
                val learn = buildList { if (offerCategory && keepCategory) add(RuleEntity(UUID.randomUUID().toString(), RuleEngine.normalize(from!!), income = income, categoryId = category.id, createdAt = now))
                    if (offerAccount && keepAccount) add(RuleEntity(UUID.randomUUID().toString(), accountHint = d.accountHint, source = d.source, accountId = account.id, createdAt = now)) }
                vm.save(AddForm(if (income) AddType.INCOME else AddType.EXPENSE, d.amountMinor!!, account.id, null, category.id, title, LocalDate.ofEpochDay(day), key, d.id, note, learn = learn)) { r -> saving = false; if (r is CommandResult.Success) onSaved(r.entryId) else error = failure(r) } } }
        if (d.canSplit && matches[d.id]?.entries.orEmpty().isEmpty() && matches[d.id]?.twin == null) {
            FilledTonalButton({
                onSplit(MoreStart(MoreKind.SPLIT, draft = d, amountMinor = d.effectMinor?.let { -it },
                    accountId = account?.id, categoryId = category?.id, title = title, notes = note, day = day))
            }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.split_bill)) }
        }
        TextButton({ unusual = !unusual }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.not_normal), fontWeight = FontWeight.SemiBold) }
        if (unusual) Group {
            MoreKind.entries.filter { it != MoreKind.PAID_FOR_ME && it != MoreKind.SPLIT && it.moneyIn == income }.forEachIndexed { i, k -> Fact(stringResource(k.label), "", i == 0) { onMore(k) } }
            Fact(stringResource(R.string.between_mine), "") { onTransfer() }; Fact(stringResource(R.string.all_details), "") { onDetails() }
        }
    }
}

@Composable
private fun Keep(text: String, on: Boolean, set: (Boolean) -> Unit) = Row(Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(12.dp)).toggleable(on, role = Role.Checkbox, onValueChange = set).heightIn(min = 48.dp).padding(horizontal = 12.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
    Checkbox(on, null); Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium) }

/** A category to tap. The chosen one is dark, and says so to a screen reader. */
@Composable
fun CategoryChip(c: CategoryEntity, on: Boolean, fill: Color, ink: Color = MaterialTheme.colorScheme.onSurface, onFill: Color = MaterialTheme.colorScheme.onSurface, onInk: Color = MaterialTheme.colorScheme.background, modifier: Modifier = Modifier, onClick: () -> Unit) { val h = haptics()
    Row(modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(13.dp)).background(if (on) onFill else fill).selectable(on, role = Role.RadioButton) { h.pick(); onClick() }.padding(horizontal = 13.dp), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
        Icon(categoryIcon(c), null, Modifier.size(18.dp), if (on) onInk else ink); Text(c.name, color = if (on) onInk else ink, fontSize = 15.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1) } }
