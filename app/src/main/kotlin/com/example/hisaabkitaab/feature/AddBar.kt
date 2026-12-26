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
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.draw.shadow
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
import com.example.hisaabkitaab.core.ui.OnBar
import com.example.hisaabkitaab.core.ui.WeightShape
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
    var error by mutableStateOf<Int?>(null)
    var saving by mutableStateOf(false)
    var epochDay by mutableLongStateOf(epochDay)
    /** What it was for. Saved as the entry's title. */
    var note by mutableStateOf(note)
    /** Stay open for the next one after saving. */
    var another by mutableStateOf(another)
    var calculating by mutableStateOf(false)
    /** The amount saved a moment ago, while staying open. */
    var justSaved by mutableStateOf<Long?>(null)
    /** Just saved, and not on the scale yet. */
    var savedId by mutableStateOf<String?>(null)

    val isSum get() = text.any { it in PadCalculator.OPERATORS }
    val parsed get() = if (isSum) PadCalculator.evaluate(text)?.let { Money.parse(it.stripTrailingZeros().toPlainString()) } ?: Money.ParseResult.Invalid(Money.Reason.MALFORMED) else Money.parse(text)
    val minor get() = (parsed as? Money.ParseResult.Ok)?.minor ?: 0L
    val draft get() = Draft(if (type == AddType.INCOME) Side.INCOME else Side.SPENDING, minor, editing)

    fun start(type: AddType, accountId: String?, categoryId: String?) { this.type = type; text = ""; this.accountId = accountId; this.categoryId = categoryId; editing = null; title = ""; note = ""; epochDay = LocalDate.now().toEpochDay(); another = false; calculating = false; fresh() }
    /** Expense instead of income, or the other way round. The amount, date and description stay. */
    fun switch(type: AddType, accountId: String?, categoryId: String?) { this.type = type; this.accountId = accountId; this.categoryId = categoryId; error = null; justSaved = null }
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
        if (next.substringAfter('.', "").length <= 2 && next.substringBefore('.').length <= 10 && done.length + next.length <= 40) text = done + next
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
private val PlateWidth = 54.dp
private val PlateHeight = 32.dp
private val PlateTop = 8.dp
private val AddWidth = 74.dp
private val Swift = CubicBezierEasing(.2f, 0f, 0f, 1f)

/** Room to keep free at the bottom of a screen so nothing ends underneath the bar. */
@Composable fun BarSpace() = Spacer(Modifier.navigationBarsPadding().height(BarHeight + 20.dp))

class BarTab(val label: Int, val icon: ImageVector, val activeIcon: ImageVector)
val BarTabs = listOf(
    BarTab(R.string.home, Icons.Outlined.Home, Icons.Filled.Home), BarTab(R.string.activity, Icons.AutoMirrored.Outlined.ReceiptLong, Icons.AutoMirrored.Filled.ReceiptLong),
    BarTab(R.string.wallets, Icons.Outlined.AccountBalanceWallet, Icons.Filled.AccountBalanceWallet), BarTab(R.string.insights, Icons.Outlined.Insights, Icons.Filled.Insights),
)

/** The navigation bar. Its + grows it into the Add menu, and choosing Expense or Income turns that into a number pad. */
@Composable
fun AddBar(
    mode: BarMode, pad: Pad, tab: Int?, onTab: (Int) -> Unit, onAdd: () -> Unit, onClose: () -> Unit,
    accounts: List<AccountBalance>, categories: List<CategoryEntity>, preview: PadPreview?, onFavourite: (String) -> Unit,
    onType: (AddType) -> Unit, onMore: (MoreKind) -> Unit, onDetails: () -> Unit, onKinds: () -> Unit, onCategories: () -> Unit, onSave: () -> Unit,
) {
    val a = LocalAccents.current
    val open = mode != BarMode.NAV
    val grown by animateFloatAsState(if (open) 1f else 0f, tween(180, easing = Swift), label = "bar")
    val dim by animateFloatAsState(if (mode == BarMode.MENU) .5f else 0f, tween(200, easing = LinearOutSlowInEasing), label = "dim")
    BackHandler(open, onClose)
    CompactText {
        val large = LocalDensity.current.fontScale.coerceIn(1f, 1.3f)
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // Behind the menu a tap closes it. Behind the pad it does nothing, so a stray touch cannot lose what was typed.
            if (open) Box(Modifier.fillMaxSize().pointerInput(mode) { detectTapGestures { if (mode == BarMode.MENU) onClose() } })
            if (dim > 0f) Box(Modifier.fillMaxSize().background(Color(0xFF130C0D).copy(alpha = dim)))
            val room = maxHeight - 96.dp
            val target = (if (mode == BarMode.PAD) (if (pad.editing == null) 316 + 128 * large + (if (pad.calculating) 48 else 0) else 282 + 90 * large).dp else (110 + 230 * large).dp).coerceAtMost(room)
            val height by animateDpAsState(target, tween(180, easing = Swift), label = "height")
            Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 16.dp).padding(bottom = 12.dp).widthIn(max = 440.dp).fillMaxWidth().height(height)) {
                CompositionLocalProvider(LocalContentColor provides Color.White) {
                    Box(Modifier.matchParentSize().graphicsLayer { shape = grow(BarHeight.toPx(), (AddWidth + 8.dp).toPx(), 26.dp.toPx(), grown); clip = true; shadowElevation = 8.dp.toPx(); ambientShadowColor = a.bar; spotShadowColor = a.bar }.background(a.bar)) {
                        if (open) Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } })
                        Layer(mode == BarMode.MENU) { Menu(large, onType, onMore) }
                        Layer(mode == BarMode.PAD) { PadKeys(pad, large, accounts, categories, preview, onFavourite, onClose, onType, onDetails, onKinds, onCategories, onSave) }
                        if (!open) BoxWithConstraints(Modifier.align(Alignment.BottomStart).padding(start = 6.dp, end = AddWidth + 14.dp).fillMaxWidth().height(BarHeight).graphicsLayer { alpha = (1 - grown * 2.5f).coerceIn(0f, 1f) }) {
                            // The place you are in rests on a weight, which slides to the next one. Away from all four there is none.
                            val each = maxWidth / BarTabs.size; var last by remember { mutableIntStateOf(tab ?: 0) }; if (tab != null) last = tab
                            val x by animateDpAsState(each * last + (each - PlateWidth) / 2, spring(Spring.DampingRatioNoBouncy, 500f), label = "plate"); val there by animateFloatAsState(if (tab == null) 0f else 1f, tween(150), label = "there")
                            Box(Modifier.offset { IntOffset(x.roundToPx(), 0) }.padding(top = PlateTop).size(PlateWidth, PlateHeight).graphicsLayer { alpha = there }.background(a.barButton, WeightShape))
                            Row(Modifier.fillMaxSize().selectableGroup()) { BarTabs.forEachIndexed { i, t -> NavItem(t, tab == i, Modifier.weight(1f)) { onTab(i) } } }
                        }
                    }
                    // A weight waiting beside the bar. It is drawn over the panel, so it stays put while the panel grows behind it.
                    if (mode != BarMode.PAD) {
                        val add = stringResource(if (open) R.string.close_menu else R.string.add)
                        val fill = lerp(MaterialTheme.colorScheme.primary, Color.White, grown); val ink = lerp(MaterialTheme.colorScheme.onPrimary, OnBar.ink, grown)
                        val touch = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }; val down by touch.collectIsPressedAsState(); val press by animateFloatAsState(if (down) .96f else 1f, tween(150, easing = LinearOutSlowInEasing), label = "press")
                        Box(Modifier.align(Alignment.BottomEnd).padding(end = 8.dp * grown).size(AddWidth, BarHeight).graphicsLayer { val k = (1 - .18f * grown) * press; scaleX = k; scaleY = k }.shadow(8.dp, WeightShape, clip = false, ambientColor = a.bar, spotColor = a.bar)
                            // Filled before it is clipped: a clipped edge is jagged, a drawn one is smooth.
                            .background(fill, WeightShape).clip(WeightShape).tappable(touch, if (open) onClose else onAdd).semantics { contentDescription = add }, Alignment.Center) {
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
        Box(Modifier.height(PlateHeight), Alignment.Center) { Icon(if (on) t.activeIcon else t.icon, null, Modifier.size(24.dp), ink) }
        Text(stringResource(t.label), color = ink, fontSize = 13.sp, lineHeight = 16.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun Menu(large: Float, onType: (AddType) -> Unit, onMore: (MoreKind) -> Unit) {
    val a = LocalAccents.current
    var lending by remember { mutableStateOf(false) }
    @Composable fun small(icon: ImageVector, label: Int, modifier: Modifier, onClick: () -> Unit) =
        Column(modifier.height(98.dp * large).clip(RoundedCornerShape(16.dp)).tappable(onClick).padding(top = 16.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
            Icon(icon, null, Modifier.size(24.dp)); Text(stringResource(label), fontSize = 14.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
        }
    @Composable fun big(icon: ImageVector, label: Int, fill: Color, ink: Color, modifier: Modifier, onClick: () -> Unit) =
        Column(modifier.height(132.dp * large).clip(RoundedCornerShape(16.dp)).background(fill).tappable(onClick).padding(horizontal = 16.dp, vertical = 14.dp), Arrangement.SpaceBetween) {
            Icon(icon, null, Modifier.size(28.dp), ink); Text(stringResource(label), color = ink, fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold)
        }
    Box(Modifier.fillMaxSize().padding(10.dp)) {
        Column(Modifier.fillMaxWidth().padding(bottom = 56.dp).verticalScroll(rememberScrollState())) {
            Row {
                small(Icons.Outlined.SwapHoriz, R.string.transfer, Modifier.weight(1f)) { onType(AddType.TRANSFER) }
                small(Icons.Outlined.Group, R.string.split_bill, Modifier.weight(1f)) { onMore(MoreKind.SPLIT) }
                Box(Modifier.weight(1f)) {
                    small(Icons.Outlined.Handshake, R.string.lend_or_borrow, Modifier.fillMaxWidth()) { lending = true }
                    DropdownMenu(lending, { lending = false }) {
                        listOf(MoreKind.LEND, MoreKind.BORROW, MoreKind.GOT_BACK, MoreKind.PAID_BACK).forEach { k -> DropdownMenuItem({ Text(stringResource(k.label)) }, { lending = false; onMore(k) }) }
                    }
                }
                small(Icons.AutoMirrored.Outlined.Undo, R.string.type_refund, Modifier.weight(1f)) { onMore(MoreKind.REFUND) }
            }
            Row(Modifier.padding(top = 6.dp), Arrangement.spacedBy(8.dp)) {
                big(Icons.Outlined.NorthEast, R.string.expense, Color.White, OnBar.ink, Modifier.weight(1f)) { onType(AddType.EXPENSE) }
                big(Icons.Outlined.SouthWest, R.string.income, a.barButton, Color.White, Modifier.weight(1f)) { onType(AddType.INCOME) }
            }
        }
        Text(stringResource(R.string.add), Modifier.align(Alignment.BottomStart).padding(start = 14.dp, bottom = 10.dp).semantics { heading() }, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun PadKeys(pad: Pad, large: Float, accounts: List<AccountBalance>, categories: List<CategoryEntity>, preview: PadPreview?, onFavourite: (String) -> Unit, onBack: () -> Unit, onType: (AddType) -> Unit, onDetails: () -> Unit, onKinds: () -> Unit, onCategories: () -> Unit, onSave: () -> Unit) {
    val a = LocalAccents.current
    val h = haptics()
    val income = pad.type == AddType.INCOME
    val account = accounts.find { it.id == pad.accountId }
    var choosing by remember { mutableStateOf(false) }
    var noting by remember { mutableStateOf(false) }
    if (noting) DescriptionDialog(pad.note, { noting = false }) { pad.note = it; noting = false }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(10.dp)) {
        Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back)) }
            if (pad.editing != null) Text(stringResource(R.string.edit_named, pad.title), Modifier.weight(1f).semantics { heading() }, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            else {
                // Everyday entries are one tap from Home. Changing between them keeps the amount.
                Row(Modifier.weight(1f).fillMaxHeight().padding(vertical = 2.dp).clip(RoundedCornerShape(14.dp)).background(a.barButton).selectableGroup()) {
                    AddType.entries.forEach { t -> val on = pad.type == t
                        Box(Modifier.weight(1f).fillMaxHeight().padding(3.dp).clip(RoundedCornerShape(11.dp)).background(if (on) Color.White else Color.Transparent).selectable(on, role = Role.Tab) { h.pick(); onType(t) }, Alignment.Center) {
                            Text(addTypeLabel(t), color = if (on) OnBar.ink else Color.White, autoSize = TextAutoSize.StepBased(11.sp, 15.sp, .5.sp), fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1) } }
                }
                IconButton(onKinds) { Icon(Icons.Outlined.MoreHoriz, stringResource(R.string.other_kinds)) }
            }
        }
        Row(Modifier.fillMaxWidth().height(46.dp * large).padding(horizontal = 12.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            val spoken = stringResource(R.string.amount) + ", Rs. " + pad.shown()
            Row(Modifier.weight(1f).clearAndSetSemantics { contentDescription = spoken; liveRegion = LiveRegionMode.Polite }, verticalAlignment = Alignment.CenterVertically) {
                Text("Rs.", Modifier.padding(end = 6.dp), fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Text(pad.shown(), Modifier.weight(1f, false), autoSize = TextAutoSize.StepBased(18.sp, 36.sp, 1.sp), fontWeight = FontWeight.Bold, letterSpacing = (-.01).em, maxLines = 1, style = LocalTextStyle.current.merge(Tabular))
                Box(Modifier.padding(start = 3.dp).size(2.dp, 32.dp).background(OnBar.go))
            }
            if (pad.editing == null) Box(Modifier.widthIn(max = 170.dp)) {
                Row(Modifier.fillMaxHeight().clip(RoundedCornerShape(12.dp)).clickable(role = Role.DropdownList) { choosing = true }.padding(start = 10.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(if (income) R.string.into_account else R.string.from_account_name, account?.name.orEmpty()), Modifier.weight(1f, false), color = Color.White, fontSize = 15.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Icon(Icons.Outlined.ArrowDropDown, null, tint = OnBar.soft)
                }
                DropdownMenu(choosing, { choosing = false }) {
                    accounts.filter { !income || it.kind.isLiquid }.forEach { x -> DropdownMenuItem({ Text(x.name) }, { pad.accountId = x.id; choosing = false }) }
                }
            } else pad.error?.let { Text(stringResource(it), Modifier.widthIn(max = 130.dp).semantics { liveRegion = LiveRegionMode.Assertive }, color = OnBar.warn, fontSize = 14.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold) }
        }
        if (pad.editing == null) {
            // What this would do, before anything is recorded.
            // Warns without blocking, like the full form does.
            val short = !income && account != null && (account.kind == AccountKind.CASH || account.kind == AccountKind.DIGITAL_WALLET) && pad.minor > account.balanceMinor
            val warning = pad.error?.let { stringResource(it) } ?: if (short) stringResource(R.string.below_zero, account.name) else null
            val sum = if (pad.isSum && pad.minor > 0) "= " + formatPkr(pad.minor).removePrefix("Rs. ") else null
            val told = warning ?: sum ?: pad.justSaved?.let { stringResource(R.string.saved_one, money(it)) } ?: preview?.takeIf { pad.minor > 0 }?.let { p ->
                val over = p.over
                listOfNotNull(if (over != null) stringResource(R.string.over_budget_by, over.first ?: stringResource(R.string.your_budget), money(over.second)) else p.budgetLeft?.let { stringResource(R.string.budget_would_leave, money(it)) }).joinToString(", ") }
            Text(told.orEmpty(), Modifier.padding(horizontal = 12.dp).fillMaxWidth().height(20.dp * large).semantics { liveRegion = LiveRegionMode.Polite }, color = if (warning != null || sum == null && pad.justSaved == null && pad.minor > 0 && preview?.over != null) OnBar.warn else if (sum != null) OnBar.go else OnBar.soft, fontSize = 14.sp, lineHeight = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val direction = if (income) CategoryDirection.INCOME else CategoryDirection.EXPENSE
            val first = remember(pad.key) { pad.categoryId } // The one used last leads, and stays put while others are tried.
            val favourite = stringResource(R.string.favourite)
            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp).height(44.dp * large).horizontalScroll(rememberScrollState()).selectableGroup(), Arrangement.spacedBy(6.dp)) {
                Box(Modifier.fillMaxHeight().widthIn(min = 46.dp).clip(RoundedCornerShape(12.dp)).background(a.barButton).tappable(onCategories), Alignment.Center) { Icon(Icons.Outlined.Search, stringResource(R.string.all_categories), Modifier.size(22.dp)) }
                val marked = preview?.favourites.orEmpty(); val used = preview?.uses.orEmpty()
                categories.filter { it.direction == direction }.sortedWith(compareByDescending<CategoryEntity> { it.id == first }.thenByDescending { it.id in marked }.thenByDescending { used[it.id] ?: 0L }).take(12).let { l -> if (l.any { it.id == pad.categoryId }) l else listOfNotNull(categories.find { it.id == pad.categoryId && it.direction == direction }) + l }.forEach { c ->
                    val on = pad.categoryId == c.id
                    Box(Modifier.fillMaxHeight().clip(RoundedCornerShape(12.dp)).background(if (on) Color.White else a.barButton).combinedClickable(role = Role.RadioButton, onLongClickLabel = favourite, onLongClick = { h.done(); onFavourite(c.id) }) { h.pick(); pad.categoryId = c.id }.semantics { selected = on; customActions = listOf(CustomAccessibilityAction(favourite) { onFavourite(c.id); true }) }.padding(horizontal = 14.dp), Alignment.Center) {
                        Text(if (c.id in marked) "★ " + c.name else c.name, color = if (on) OnBar.ink else Color.White, fontSize = 15.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1)
                    }
                }
            }
        }
        if (pad.editing == null) Row(Modifier.fillMaxWidth().height(44.dp * large).padding(bottom = 2.dp).horizontalScroll(rememberScrollState()), Arrangement.spacedBy(2.dp)) {
            @Composable fun tool(text: String, on: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) = Box(modifier.fillMaxHeight().clip(RoundedCornerShape(12.dp)).background(if (on) a.barButton else Color.Transparent).tappable(onClick).padding(horizontal = 10.dp), Alignment.Center) { Text(text, color = if (on) Color.White else OnBar.soft, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1) }
            tool(pad.note.ifBlank { stringResource(R.string.description) }.let { if (it.length > 18) it.take(17) + "…" else it }, pad.note.isNotBlank()) { noting = true }
            Box { var days by remember { mutableStateOf(false) }; val today = LocalDate.now().toEpochDay()
                tool(dayLabel(pad.epochDay), pad.epochDay != today) { days = true }
                DropdownMenu(days, { days = false }) { (0L..6L).forEach { n -> DropdownMenuItem({ Text(dayLabel(today - n)) }, { pad.epochDay = today - n; days = false }) }; DropdownMenuItem({ Text(stringResource(R.string.another_date)) }, { days = false; onDetails() }) } }
            tool(stringResource(R.string.more_details), onClick = onDetails)
            tool(stringResource(R.string.calculator), pad.calculating) { pad.calculating = !pad.calculating }
            tool(stringResource(R.string.add_another), pad.another, Modifier.semantics { selected = pad.another }) { pad.another = !pad.another }
            if (pad.text.isNotEmpty()) tool(stringResource(R.string.clear)) { pad.clear() }
        }
        if (pad.calculating && pad.editing == null) Row(Modifier.fillMaxWidth().height(48.dp).padding(bottom = 4.dp), Arrangement.spacedBy(4.dp)) { PadCalculator.OPERATORS.forEach { o ->
            val name = stringResource(when (o) { '+' -> R.string.op_plus; '−' -> R.string.op_minus; '×' -> R.string.op_times; else -> R.string.op_divide })
            Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(12.dp)).background(a.barButton).tappable { pad.press(o.toString()) }.semantics { contentDescription = name }, Alignment.Center) { Text(o.toString(), fontSize = 22.sp, fontWeight = FontWeight.Medium) } } }
        val key = if (pad.editing == null) 46.dp else 48.dp + 13.5.dp * large
        Row(Modifier.padding(top = 2.dp), Arrangement.spacedBy(4.dp)) {
            Column(Modifier.weight(3f), Arrangement.spacedBy(4.dp)) {
                listOf("123", "456", "789").map { r -> r.map { it.toString() } }.plusElement(listOf(".", "0", "000")).forEach { r ->
                    Row(Modifier.height(key), Arrangement.spacedBy(4.dp)) { r.forEach { k ->
                        Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(12.dp)).tappable { pad.press(k) }, Alignment.Center) { Text(k, fontSize = 22.sp, fontWeight = FontWeight.Medium) }
                    } }
                }
            }
            Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                Box(Modifier.fillMaxWidth().height(key).clip(RoundedCornerShape(12.dp)).combinedClickable(role = Role.Button, onLongClickLabel = stringResource(R.string.clear), onLongClick = { h.done(); pad.clear() }) { h.tick(); pad.press(Pad.DELETE) }, Alignment.Center) { Icon(Icons.AutoMirrored.Outlined.Backspace, stringResource(R.string.delete_digit), Modifier.size(24.dp)) }
                Box(Modifier.fillMaxWidth().height(key * 3 + 8.dp).clip(RoundedCornerShape(16.dp)).background(OnBar.go).clickable(!pad.saving, role = Role.Button, onClick = onSave), Alignment.Center) {
                    Text(stringResource(if (pad.editing != null) R.string.save else R.string.add), color = OnBar.ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun DescriptionDialog(initial: String, close: () -> Unit, done: (String) -> Unit) {
    var text by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(initial) }
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    AlertDialog(close, { TextButton({ done(text.trim()) }) { Text(stringResource(R.string.done)) } }, dismissButton = { TextButton(close) { Text(stringResource(R.string.cancel)) } }, title = { Text(stringResource(R.string.description)) }, text = {
        OutlinedTextField(text, { text = it.take(120) }, Modifier.fillMaxWidth().then(Modifier.focusRequester(focus)), label = { Text(stringResource(R.string.description_hint)) }, singleLine = true,
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Sentences, imeAction = androidx.compose.ui.text.input.ImeAction.Done), keyboardActions = androidx.compose.foundation.text.KeyboardActions { done(text.trim()) })
        LaunchedEffect(Unit) { focus.requestFocus() }
    })
}
