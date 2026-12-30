package com.example.hisaabkitaab.feature

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.core.money.Money
import com.example.hisaabkitaab.core.money.formatPkr
import com.example.hisaabkitaab.domain.budget.PadCalculator
import com.example.hisaabkitaab.core.ui.LocalAccents
import com.example.hisaabkitaab.data.local.AccountBalance
import com.example.hisaabkitaab.data.local.CategoryDirection
import com.example.hisaabkitaab.data.local.CategoryEntity
import com.example.hisaabkitaab.data.repository.AddType
import com.example.hisaabkitaab.data.repository.EditableEntry
import com.example.hisaabkitaab.domain.ledger.AccountKind
import com.example.hisaabkitaab.domain.scale.Draft
import com.example.hisaabkitaab.domain.scale.Side
import java.text.NumberFormat
import java.time.LocalDate
import java.util.UUID

enum class BarMode { NAV, MENU, PAD }

/** What the typed amount would do. [over] is the budget it would pass, by name unless it is the overall one, and by how much. */
class PadPreview(val budgetLeft: Long?, val over: Pair<String?, Long>?, val favourites: Set<String>, val uses: Map<String, Long>)

/** What the number pad is holding. Kept through rotation, with one key per use so repeated taps can only ever post once. */
@Stable
class Pad private constructor(type: AddType, text: String, accountId: String?, categoryId: String?, editing: String?, title: String, key: String, epochDay: Long, note: String, another: Boolean) {
    constructor() : this(AddType.EXPENSE, "", null, null, null, "", UUID.randomUUID().toString(), LocalDate.now().toEpochDay(), "", false)
    var type by mutableStateOf(type); private set
    var text by mutableStateOf(text); private set
    var accountId by mutableStateOf(accountId)
    var categoryId by mutableStateOf(categoryId)
    /** The entry whose amount is being changed, or null for a new one. */
    var editing by mutableStateOf(editing); private set
    var title by mutableStateOf(title); private set
    var key = key; private set
    private var problem by mutableStateOf<Int?>(null)
    /** Counts refusals, so the same mistake twice is noticed twice. */
    var refusals by mutableIntStateOf(0); private set
    var error: Int? get() = problem; set(v) { problem = v; if (v != null) refusals++ }
    var saving by mutableStateOf(false)
    var epochDay by mutableLongStateOf(epochDay)
    /** What it was for. Saved as the entry's title. */
    var note by mutableStateOf(note)
    /** Made while this was open, so it is shown first. */
    var created by mutableStateOf<String?>(null)
    /** Stay open for the next one after saving. */
    var another by mutableStateOf(another)
    var calculating by mutableStateOf(false)
    /** The amount saved a moment ago, while staying open. */
    var justSaved by mutableStateOf<Long?>(null)
    /** Just saved, and not on the scale yet. */
    var savedId by mutableStateOf<String?>(null)
    /** A line under the amount has something to say, and where the open card ends at the top, in pixels. Home fits the scale above it. */
    var telling by mutableStateOf(false)
    var top by mutableFloatStateOf(0f)

    val isSum get() = text.any { it in PadCalculator.OPERATORS }
    val parsed get() = if (isSum) PadCalculator.evaluate(text)?.let { Money.parse(it.stripTrailingZeros().toPlainString()) } ?: Money.ParseResult.Invalid(Money.Reason.MALFORMED) else Money.parse(text)
    val minor get() = (parsed as? Money.ParseResult.Ok)?.minor ?: 0L
    val draft get() = Draft(if (type == AddType.INCOME) Side.INCOME else Side.SPENDING, minor, editing)

    fun start(type: AddType, accountId: String?, categoryId: String?) { this.type = type; text = ""; this.accountId = accountId; this.categoryId = categoryId; editing = null; title = ""; note = ""; created = null; epochDay = LocalDate.now().toEpochDay(); another = false; calculating = false; fresh() }
    /** Ready for another of the same kind, from the same account. */
    fun next(saved: Long) { text = ""; note = ""; fresh(); justSaved = saved }
    fun clear() { text = ""; error = null }
    fun edit(e: EditableEntry, title: String) { type = e.type; text = Money.toInput(e.amountMinor); accountId = e.accountId; categoryId = e.categoryId; editing = e.id; this.title = title; fresh() }
    private fun fresh() { key = UUID.randomUUID().toString(); error = null; saving = false; savedId = null; justSaved = null }

    fun press(k: String) {
        error = null; justSaved = null
        if (k.length == 1 && k[0] in PadCalculator.OPERATORS) { if (text.isNotEmpty() && text.length < 40) text = text.trimEnd { it in PadCalculator.OPERATORS } + k; return }
        if (k == DELETE) { text = text.dropLast(1); return }
        // Only the number being typed is checked; what stands before a sign is finished.
        val done = text.substring(0, text.indexOfLast { it in PadCalculator.OPERATORS } + 1); val number = text.substring(done.length)
        if (k == ".") { if ('.' !in number) text = done + number.ifEmpty { "0" } + "."; return }
        val next = (number + k).let { if ('.' in it) it else it.trimStart('0').ifEmpty { "0" } }
        if (next.substringAfter('.', "").length <= 2 && next.substringBefore('.').length <= 18 && done.length + next.length <= 40) text = done + next
    }

    /** What was typed, with the thousands separated as they will be once saved. */
    fun shown(): String { val out = StringBuilder(); var n = ""
        fun put() { if (n.isNotEmpty() || out.isEmpty()) out.append(NumberFormat.getIntegerInstance().format(n.substringBefore('.').ifEmpty { "0" }.toLong())).append(if ('.' in n) "." + n.substringAfter('.') else ""); n = "" }
        text.forEach { c -> if (c in PadCalculator.OPERATORS) { put(); out.append(' ').append(c).append(' ') } else n += c }; put(); return out.toString().trimEnd() }

    companion object {
        const val DELETE = "del"
        val Saver = listSaver<Pad, String?>({ listOf(it.type.name, it.text, it.accountId, it.categoryId, it.editing, it.title, it.key, "${it.epochDay}", it.note, "${it.another}") },
            { Pad(AddType.valueOf(it[0]!!), it[1]!!, it[2], it[3], it[4], it[5]!!, it[6]!!, it[7]!!.toLong(), it[8]!!, it[9].toBoolean()) })
    }
}

/** Every key and tile on the bar answers the finger the same way. */
private fun Modifier.tappable(onClick: () -> Unit) = composed { val h = haptics(); clickable(role = Role.Button) { h.tick(); onClick() } }

private fun Modifier.tappable(source: androidx.compose.foundation.interaction.MutableInteractionSource, onClick: () -> Unit) = composed { val h = haptics(); clickable(source, LocalIndication.current, role = Role.Button) { h.tick(); onClick() } }

private val BarHeight = 68.dp
private const val TellHeight = 18f
private val PlateWidth = 50.dp
private val PlateHeight = 32.dp
private val PlateTop = 8.dp
private val AddSize = 58.dp
private val Sign = Color(0xFFA62757)
private val Swift = CubicBezierEasing(.2f, 0f, 0f, 1f)

/** Room to keep free at the bottom of a screen so nothing ends underneath the bar. */
@Composable fun BarSpace() = Spacer(Modifier.navigationBarsPadding().height(BarHeight + 20.dp))

class BarTab(val label: Int, val icon: ImageVector, val activeIcon: ImageVector)
val BarTabs = listOf(
    BarTab(R.string.home, Icons.Outlined.Home, Icons.Filled.Home), BarTab(R.string.activity, Icons.AutoMirrored.Outlined.ReceiptLong, Icons.AutoMirrored.Filled.ReceiptLong),
    BarTab(R.string.wallets, Icons.Outlined.AccountBalanceWallet, Icons.Filled.AccountBalanceWallet), BarTab(R.string.insights, Icons.Outlined.Insights, Icons.Filled.Insights),
)

/** The navigation bar. Its + opens the Add sheet, and choosing Expense or Receive there turns the bar into a number pad. */
@Composable
fun AddBar(
    mode: BarMode, pad: Pad, tab: Int?, onTab: (Int) -> Unit, onAdd: () -> Unit, onClose: () -> Unit,
    accounts: List<AccountBalance>, categories: List<CategoryEntity>, preview: PadPreview?, onFavourite: (String) -> Unit,
    onDetails: () -> Unit, onCategories: () -> Unit, onSave: () -> Unit,
) {
    val a = LocalAccents.current
    val open = mode != BarMode.NAV
    val grown by animateFloatAsState(if (open) 1f else 0f, tween(180, easing = Swift), label = "bar")
    BackHandler(open, onClose)
    CompactText {
        val large = LocalDensity.current.fontScale.coerceIn(1f, 1.3f)
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // A tap outside closes either. An amount already typed can be brought back from the message that follows.
            if (open) Box(Modifier.fillMaxSize().pointerInput(mode) { detectTapGestures { onClose() } })
            val room = maxHeight - 96.dp
            // On a short screen the keys are a little lower, so the balance is not covered. On a narrow one the tools are words without icons, so all four fit.
            val short = maxHeight < 720.dp; val narrow = maxWidth < 350.dp
            val target = ((if (pad.editing == null) 329 + 130 * large + (if (pad.calculating) 48 else 0) else 321 + 46 * large) + (if (pad.telling) TellHeight * large else 0f) - (if (short) 22 else 0)).dp.coerceAtMost(room)
            val under = WindowInsets.navigationBars.getBottom(LocalDensity.current); val top = with(LocalDensity.current) { (maxHeight - 12.dp - target).toPx() - under }; SideEffect { pad.top = top }
            val height by animateDpAsState(target, tween(180, easing = Swift), label = "height")
            Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 16.dp - 6.dp * grown).padding(bottom = 12.dp).widthIn(max = 440.dp).fillMaxWidth().height(height)) {
                CompositionLocalProvider(LocalContentColor provides if (open) a.padInk else Color.White) {
                    Box(Modifier.matchParentSize().graphicsLayer { shape = grow(BarHeight.toPx(), 0f, (24 + 6 * grown).dp.toPx(), grown); clip = true; shadowElevation = 8.dp.toPx(); ambientShadowColor = a.bar; spotShadowColor = a.bar }.background(lerp(a.bar, a.pad, grown))) {
                        if (open) Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } })
                        Layer(mode == BarMode.PAD) { PadKeys(pad, large, short, narrow, accounts, categories, preview, onFavourite, onClose, onDetails, onCategories, onSave) }
                        if (!open) BoxWithConstraints(Modifier.align(Alignment.BottomStart).padding(horizontal = 6.dp).fillMaxWidth().height(BarHeight).graphicsLayer { alpha = (1 - grown * 2.5f).coerceIn(0f, 1f) }) {
                            // The place you are in has a light behind it, which slides to the next one. Away from all four there is none. The middle is kept for +.
                            val each = maxWidth / (BarTabs.size + 1); var last by remember { mutableIntStateOf(tab ?: 0) }; if (tab != null) last = tab
                            val x by animateDpAsState(each * (if (last < 2) last else last + 1) + (each - PlateWidth) / 2, spring(Spring.DampingRatioNoBouncy, 500f), label = "plate"); val there by animateFloatAsState(if (tab == null) 0f else 1f, tween(150), label = "there")
                            Box(Modifier.offset { IntOffset(x.roundToPx(), 0) }.padding(top = PlateTop).size(PlateWidth, PlateHeight).graphicsLayer { alpha = there }.background(Color.White, RoundedCornerShape(13.dp)))
                            Row(Modifier.fillMaxSize().selectableGroup()) { BarTabs.forEachIndexed { i, t -> if (i == 2) Spacer(Modifier.weight(1f)); NavItem(t, tab == i, Modifier.weight(1f)) { onTab(i) } } }
                        }
                    }
                    // In the middle of the bar, within reach of either thumb. As the menu opens it moves to the corner and turns into its close button.
                    if (mode != BarMode.PAD) {
                        val add = stringResource(if (open) R.string.close_menu else R.string.add)
                        val ink = Sign
                        val touch = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }; val down by touch.collectIsPressedAsState(); val press by animateFloatAsState(if (down) .96f else 1f, tween(150, easing = LinearOutSlowInEasing), label = "press")
                        Box(Modifier.align(BiasAlignment(grown, 1f)).padding(end = 6.dp * grown, bottom = (BarHeight - AddSize) / 2).size(AddSize).graphicsLayer { val k = (1 - .14f * grown) * press; scaleX = k; scaleY = k }
                            .background(Color.White, CircleShape).clip(CircleShape).tappable(touch, if (open) onClose else onAdd).semantics { contentDescription = add }, Alignment.Center) {
                            // Drawn rather than taken from the icon set, whose plus sits half a pixel off centre in this shape.
                            Canvas(Modifier.size(22.dp).rotate(45 * grown)) {
                                val w = 2.75.dp.toPx(); val half = w / 2
                                drawLine(ink, Offset(half, center.y), Offset(size.width - half, center.y), w, StrokeCap.Round); drawLine(ink, Offset(center.x, half), Offset(center.x, size.height - half), w, StrokeCap.Round)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Shows the bar, which leaves room for the + beside it, and more of the panel behind it as [part] goes to 1. */
private fun grow(collapsed: Float, beside: Float, corner: Float, part: Float): Shape = GenericShape { size, _ ->
    addRoundRect(RoundRect(0f, (size.height - collapsed).coerceAtLeast(0f) * (1 - part), size.width - beside * (1 - part), size.height, CornerRadius(corner)))
}

@Composable
private fun BoxScope.Layer(visible: Boolean, content: @Composable () -> Unit) =
    androidx.compose.animation.AnimatedVisibility(visible, Modifier.matchParentSize(), enter = fadeIn(tween(180, 90, LinearOutSlowInEasing)), exit = fadeOut(tween(120, easing = LinearOutSlowInEasing))) { content() }

@Composable
private fun NavItem(t: BarTab, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val ink by animateColorAsState(if (on) Color.White else LocalAccents.current.barSoft, tween(150), label = "ink"); val h = haptics()
    Column(modifier.fillMaxHeight().clip(RoundedCornerShape(20.dp)).selectable(on, role = Role.Tab) { h.pick(); onClick() }.padding(top = PlateTop), Arrangement.spacedBy(3.dp), Alignment.CenterHorizontally) {
        Box(Modifier.height(PlateHeight), Alignment.Center) { Icon(if (on) t.activeIcon else t.icon, null, Modifier.size(24.dp), if (on) Sign else ink) }
        Text(stringResource(t.label), color = ink, autoSize = TextAutoSize.StepBased(9.sp, 13.sp, .5.sp), lineHeight = 1.23.em, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun PadKeys(pad: Pad, large: Float, short: Boolean, narrow: Boolean, accounts: List<AccountBalance>, categories: List<CategoryEntity>, preview: PadPreview?, onFavourite: (String) -> Unit, onBack: () -> Unit, onDetails: () -> Unit, onCategories: () -> Unit, onSave: () -> Unit) {
    val a = LocalAccents.current; val h = haptics(); val income = pad.type == AddType.INCOME; val adding = pad.editing == null
    val account = accounts.find { it.id == pad.accountId }; val round = RoundedCornerShape(13.dp)
    var choosing by remember { mutableStateOf(false) }; var noting by remember { mutableStateOf(false) }; var more by remember { mutableStateOf(false) }
    if (noting) DescriptionDialog(pad.note, { noting = false }) { pad.note = it; noting = false }
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp)) {
      Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth().height(44.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
            IconButton(onBack, Modifier.size(44.dp)) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back)) }
            Text(if (!adding) stringResource(R.string.edit_named, pad.title) else addTypeLabel(pad.type), Modifier.weight(1f).semantics { heading() }, autoSize = TextAutoSize.StepBased(13.sp, 18.sp, .5.sp), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (adding) Box {
                val says = stringResource(if (income) R.string.into_account else R.string.from_account_name, account?.name.orEmpty())
                Row(Modifier.heightIn(min = 40.dp).widthIn(max = 190.dp).clip(round).background(a.padKey).clickable(role = Role.DropdownList) { choosing = true }.clearAndSetSemantics { contentDescription = says; role = Role.DropdownList; onClick { choosing = true; true } }.padding(start = 8.dp, end = 6.dp), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
                    if (account != null) InstitutionIcon(account.name, account.kind, 24.dp)
                    Text(account?.name.orEmpty(), Modifier.weight(1f, false), fontSize = 15.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis); Icon(Icons.Outlined.ArrowDropDown, null, tint = a.padSoft)
                }
                DropdownMenu(choosing, { choosing = false }) { accounts.filter { !income || it.kind.isLiquid }.forEach { x -> DropdownMenuItem({ Text(x.name) }, { pad.accountId = x.id; choosing = false }, leadingIcon = { InstitutionIcon(x.name, x.kind, 26.dp) }) } }
            }
        }
        val spoken = stringResource(R.string.amount) + ", Rs. " + pad.shown()
        Row(Modifier.fillMaxWidth().height(46.dp * large).shakes(pad.refusals).clearAndSetSemantics { contentDescription = spoken; liveRegion = LiveRegionMode.Polite }, Arrangement.Center, Alignment.CenterVertically) {
            val ink = if (pad.text.isEmpty()) a.padSoft else a.padInk
            Text("Rs.", Modifier.padding(end = 6.dp), color = ink, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Text(pad.shown(), Modifier.weight(1f, false), color = ink, autoSize = TextAutoSize.StepBased(18.sp, 42.sp, 1.sp), fontWeight = FontWeight.Bold, letterSpacing = (-.02).em, maxLines = 1, style = LocalTextStyle.current.merge(Tabular))
        }
        // What this would do, before anything is recorded. It warns without blocking, like the full form does.
        val lacking = adding && !income && account != null && (account.kind == AccountKind.CASH || account.kind == AccountKind.DIGITAL_WALLET) && pad.minor > account.balanceMinor
        val warning = pad.error?.let { stringResource(it) } ?: if (lacking) stringResource(R.string.below_zero, account.name) else null
        val sum = if (pad.isSum && pad.minor > 0) "= " + formatPkr(pad.minor).removePrefix("Rs. ") else null
        val told = warning ?: sum ?: pad.justSaved?.let { stringResource(R.string.saved_one, money(it)) } ?: preview?.takeIf { adding && pad.minor > 0 }?.let { p -> val over = p.over
            if (over != null) stringResource(R.string.over_budget_by, over.first ?: stringResource(R.string.your_budget), money(over.second)) else p.budgetLeft?.let { stringResource(R.string.budget_would_leave, money(it)) } }
        // It takes room only while it says something. The card then grows upwards, so the keys stay under the finger.
        SideEffect { pad.telling = told != null }; val telling by animateDpAsState(if (told != null) TellHeight.dp * large else 0.dp, tween(180, easing = Swift), label = "telling")
        Text(told.orEmpty(), Modifier.fillMaxWidth().height(telling).semantics { liveRegion = LiveRegionMode.Polite }, color = if (warning != null || sum == null && pad.justSaved == null && pad.minor > 0 && preview?.over != null) a.padWarn else a.padSoft, fontSize = 14.sp, lineHeight = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        if (adding) {
            val direction = if (income) CategoryDirection.INCOME else CategoryDirection.EXPENSE; val favourite = stringResource(R.string.favourite)
            val first = remember(pad.key) { pad.categoryId } // Leads, and stays put while others are tried.
            val marked = preview?.favourites.orEmpty(); val used = preview?.uses.orEmpty()
            val sorted = categories.filter { it.direction == direction }.sortedWith(compareByDescending<CategoryEntity> { it.id == pad.created }.thenByDescending { it.id == first }.thenByDescending { it.id in marked }.thenByDescending { used[it.id] ?: 0L })
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(44.dp * large).horizontalScroll(rememberScrollState()).selectableGroup(), Arrangement.spacedBy(7.dp)) {
                @Composable fun chip(c: CategoryEntity) { val on = pad.categoryId == c.id
                    Row(Modifier.fillMaxHeight().clip(round).background(if (on) a.padOn else a.padKey).combinedClickable(role = Role.RadioButton, onLongClickLabel = favourite, onLongClick = { h.done(); onFavourite(c.id) }) { h.pick(); pad.categoryId = c.id }.semantics { selected = on; customActions = listOf(CustomAccessibilityAction(favourite) { onFavourite(c.id); true }) }.padding(horizontal = 12.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                        val ink = if (on) a.onPadOn else a.padInk; Icon(if (c.id in marked) Icons.Outlined.StarOutline else categoryIcon(c), null, Modifier.size(18.dp), ink); Text(c.name, color = ink, fontSize = 15.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1) } }
                sorted.forEach { chip(it) }
                Row(Modifier.fillMaxHeight().clip(round).border(1.5.dp, a.padSoft, round).tappable(onCategories).padding(start = 9.dp, end = 13.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) { Icon(Icons.Outlined.Add, null, Modifier.size(18.dp)); Text(stringResource(R.string.custom), fontSize = 15.sp, fontWeight = FontWeight.Medium) }
            }
            // With large text they keep their words and the row can be moved instead.
            val roomy = large < 1.12f
            Row(Modifier.fillMaxWidth().height(40.dp * large).then(if (roomy) Modifier else Modifier.horizontalScroll(rememberScrollState())), Arrangement.spacedBy(if (roomy) 0.dp else 14.dp)) {
                @Composable fun part(w: Float) = if (roomy) Modifier.weight(w) else Modifier.widthIn(max = 200.dp)
                @Composable fun tool(icon: ImageVector, text: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) = Row(modifier.fillMaxHeight().clip(round).tappable(onClick).padding(horizontal = 4.dp), Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
                    val ink = if (on) a.go else a.padSoft; if (!narrow || !roomy) Icon(icon, null, Modifier.size(16.dp), ink); Text(text, color = ink, fontSize = 14.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                tool(Icons.Outlined.Edit, pad.note.ifBlank { stringResource(R.string.note) }, pad.note.isNotBlank(), part(1f)) { noting = true }
                Box(part(1f)) { var days by remember { mutableStateOf(false) }; val today = LocalDate.now().toEpochDay()
                    tool(Icons.Outlined.CalendarToday, dayLabel(pad.epochDay), pad.epochDay != today, if (roomy) Modifier.fillMaxWidth() else Modifier) { days = true }
                    DropdownMenu(days, { days = false }) { (0L..6L).forEach { n -> DropdownMenuItem({ Text(dayLabel(today - n)) }, { pad.epochDay = today - n; days = false }) }; DropdownMenuItem({ Text(stringResource(R.string.another_date)) }, { days = false; onDetails() }) } }
                tool(Icons.Outlined.Calculate, stringResource(R.string.calculator), pad.calculating, part(1.25f)) { pad.calculating = !pad.calculating }
                Box(part(.9f)) { tool(Icons.Outlined.MoreHoriz, stringResource(R.string.more), pad.another, if (roomy) Modifier.fillMaxWidth() else Modifier) { more = true }
                    DropdownMenu(more, { more = false }) {
                        DropdownMenuItem({ Text(stringResource(R.string.more_details)) }, { more = false; onDetails() }, leadingIcon = { Icon(Icons.Outlined.Tune, null) })
                        DropdownMenuItem({ Text(stringResource(R.string.add_another)) }, { pad.another = !pad.another; more = false }, Modifier.semantics { selected = pad.another }, leadingIcon = { Icon(if (pad.another) Icons.Outlined.CheckBox else Icons.Outlined.CheckBoxOutlineBlank, null) })
                        if (pad.text.isNotEmpty()) DropdownMenuItem({ Text(stringResource(R.string.clear)) }, { pad.clear(); more = false }, leadingIcon = { Icon(Icons.AutoMirrored.Outlined.Backspace, null) }) } }
            }
            if (pad.calculating) Row(Modifier.fillMaxWidth().height(48.dp).padding(bottom = 4.dp), Arrangement.spacedBy(6.dp)) { PadCalculator.OPERATORS.forEach { o ->
                val name = stringResource(when (o) { '+' -> R.string.op_plus; '−' -> R.string.op_minus; '×' -> R.string.op_times; else -> R.string.op_divide })
                Box(Modifier.weight(1f).fillMaxHeight().clip(round).background(a.tile).tappable { pad.press(o.toString()) }.semantics { contentDescription = name }, Alignment.Center) { Text(o.toString(), fontSize = 22.sp, fontWeight = FontWeight.Medium) } } }
        }
        Column(Modifier.padding(top = 4.dp), Arrangement.spacedBy(if (short) 4.dp else 6.dp)) { val tall = if (short) 40.dp else 44.dp
            @Composable fun RowScope.key(k: String) = Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(14.dp)).background(a.padKey).tappable { pad.press(k) }, Alignment.Center) { Text(k, fontSize = 22.sp, fontWeight = FontWeight.Medium) }
            listOf("123", "456", "789").forEach { r -> Row(Modifier.height(tall), Arrangement.spacedBy(6.dp)) { r.forEach { key(it.toString()) } } }
            Row(Modifier.height(tall), Arrangement.spacedBy(6.dp)) { key("."); key("0")
                Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(14.dp)).background(a.padKey).combinedClickable(role = Role.Button, onLongClickLabel = stringResource(R.string.clear), onLongClick = { h.done(); pad.clear() }) { h.tick(); pad.press(Pad.DELETE) }, Alignment.Center) { Icon(Icons.AutoMirrored.Outlined.Backspace, stringResource(R.string.delete_digit), Modifier.size(22.dp)) } }
        }
      }
        // Never scrolled away, however small the screen or large the text.
        Spacer(Modifier.height(8.dp))
        GoButton(stringResource(if (!adding) R.string.save else if (income) R.string.add_received else R.string.add_expense), !pad.saving, 52.dp, onSave)
    }
}

@Composable
private fun DescriptionDialog(initial: String, close: () -> Unit, done: (String) -> Unit) {
    var text by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(initial) }
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    val leaveForm = guardEdits(close, text)
    AlertDialog(leaveForm, { TextButton({ done(text.trim()) }) { Text(stringResource(R.string.done)) } }, dismissButton = { TextButton(leaveForm) { Text(stringResource(R.string.cancel)) } }, title = { Text(stringResource(R.string.description)) }, text = {
        OutlinedTextField(text, { text = it.take(120) }, Modifier.fillMaxWidth().then(Modifier.focusRequester(focus)), label = { Text(stringResource(R.string.description_hint)) }, singleLine = true,
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Sentences, imeAction = androidx.compose.ui.text.input.ImeAction.Done), keyboardActions = androidx.compose.foundation.text.KeyboardActions { done(text.trim()) })
        LaunchedEffect(Unit) { focus.requestFocus() }
    })
}
