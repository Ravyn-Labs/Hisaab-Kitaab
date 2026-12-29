package com.example.hisaabkitaab.feature

import android.graphics.Bitmap
import com.example.hisaabkitaab.domain.capture.BankSender
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import com.example.hisaabkitaab.data.local.ActivityRow
import com.example.hisaabkitaab.domain.ledger.EntryType
import com.example.hisaabkitaab.domain.capture.BankSenders
import com.example.hisaabkitaab.platform.notifications.BankFace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.core.ui.LocalAccents
import com.example.hisaabkitaab.domain.ledger.AccountKind

/** A place people here keep money. Choosing one fills in its name and type. */
class Institution(val name: String, val kind: AccountKind, /** Its initials. The real logos belong to their owners and are not bundled. */ val mark: String)
val Institutions = listOf(Institution("Meezan Bank", AccountKind.BANK, "MB"), Institution("JazzCash", AccountKind.DIGITAL_WALLET, "JC"), Institution("Easypaisa", AccountKind.DIGITAL_WALLET, "EP"), Institution("SadaPay", AccountKind.DIGITAL_WALLET, "SP"))

/** [name], or the next free number after it, so two accounts at one place are never mixed up. */
fun freeName(name: String, used: List<String>): String { val u = used.map { it.trim().lowercase() }; return if (name.lowercase() !in u) name else (2..99).map { "$name $it" }.first { it.lowercase() !in u } }

/** The user's accounts by name, for lists that only know what an account is called. */
val LocalAccountKinds = staticCompositionLocalOf<Map<String, AccountKind>> { emptyMap() }

@Composable
internal fun institutionBitmap(bank: BankSender?): Bitmap? {
    val context = LocalContext.current
    if (bank == null) return null
    // Restarting a producer alone keeps its previous bitmap when a row changes banks.
    return key(bank) {
        produceState(BankFace.ready(bank)) {
            if (value == null) value = withContext(Dispatchers.IO) { BankFace.of(context, bank, null) }
        }.value
    }
}

/** An account's face: its bank's own app icon when that app is on this phone, else the initials. Cash and cards of no known bank get a plain sign. */
@Composable
fun InstitutionIcon(name: String, kind: AccountKind, size: Dp = 36.dp) {
    val bank = remember(name, kind) { if (kind == AccountKind.CASH || kind == AccountKind.BROKER) null else BankSenders.of(name) }
    val shown = institutionBitmap(bank); val shape = RoundedCornerShape(size * .28f)
    if (shown != null) return Image(remember(shown) { shown.asImageBitmap() }, null, Modifier.size(size).clip(shape))
    Box(Modifier.size(size).clip(shape).background(LocalAccents.current.tile).clearAndSetSemantics { }, Alignment.Center) {
        val written = kind == AccountKind.BANK || kind == AccountKind.DIGITAL_WALLET
        val mark = bank?.mark?.takeIf { written } ?: name.trim().split(' ').filter { it.firstOrNull()?.isLetter() == true }.take(2).joinToString("") { it.take(1).uppercase() }.takeIf { written }
        if (mark.isNullOrEmpty()) Icon(when (kind) { AccountKind.CASH -> Icons.Outlined.Payments; AccountKind.CREDIT_CARD -> Icons.Outlined.CreditCard; AccountKind.BROKER -> Icons.AutoMirrored.Outlined.ShowChart; else -> Icons.Outlined.AccountBalance }, null, Modifier.size(size * .55f))
        else CompactText { Text(mark, fontSize = (size.value * if (mark.length > 2) .33f else .39f).sp, fontWeight = FontWeight.Bold) }
    }
}

/** The face of an entry: the account the money went through. Between own accounts, or with nobody's account in it, its kind says more. */
@Composable
fun EntryFace(r: ActivityRow, size: Dp = 40.dp) { val name = r.accountNames?.takeIf { " → " !in it }; val kind = LocalAccountKinds.current[name]
    if (name != null && kind != null) InstitutionIcon(name, kind, size)
    else Box(Modifier.size(size).background(LocalAccents.current.tile, RoundedCornerShape(size * .28f)), Alignment.Center) { Icon(entryIcon(r), null, Modifier.size(size * .52f)) } }

/** "2:41 PM", or the phone's own way of writing it. */
@Composable
fun clockText(t: java.time.LocalTime): String { val h24 = android.text.format.DateFormat.is24HourFormat(LocalContext.current); return t.format(java.time.format.DateTimeFormatter.ofPattern(if (h24) "HH:mm" else "h:mm a", java.util.Locale.ENGLISH)) }

/** The one quiet line under a name: who else it is with, and the time. Without a time, the kind of entry when it is not a plain one. */
@Composable
fun entryNote(r: ActivityRow, title: String): String = listOfNotNull(r.people, r.clock()?.let { clockText(it) } ?: typeLabel(r.type).takeIf { it != title && r.people == null && r.type != EntryType.EXPENSE && r.type != EntryType.INCOME }).joinToString(", ")

@Composable
fun InstitutionChips(selected: Set<String>, pick: (Institution?) -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val cash = Institution(stringResource(R.string.kind_cash), AccountKind.CASH, "")
    (listOf(cash) + Institutions).forEach { i -> FilterChip(i.name in selected, { pick(i) }, { Text(i.name) }, Modifier.heightIn(min = 48.dp)) }
    FilterChip(false, { pick(null) }, { Text(stringResource(R.string.other_bank)) }, Modifier.heightIn(min = 48.dp))
}

/** People are round, accounts are square and things with a weight are weights. */
@Composable
fun PersonMark(name: String) = Box(Modifier.size(40.dp).clip(androidx.compose.foundation.shape.CircleShape).background(LocalAccents.current.tile).clearAndSetSemantics { }, Alignment.Center) { CompactText { Text(name.trim().take(1).uppercase(), fontSize = 17.sp, fontWeight = FontWeight.Bold) } }
