package com.example.hisaabkitaab.feature

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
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

@Composable
fun InstitutionIcon(name: String, kind: AccountKind) = Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(LocalAccents.current.tile).clearAndSetSemantics { }, Alignment.Center) {
    val mark = Institutions.find { name.trim().startsWith(it.name, true) }?.mark ?: com.example.hisaabkitaab.domain.capture.BankSenders.of(name)?.mark?.takeIf { kind == AccountKind.BANK || kind == AccountKind.DIGITAL_WALLET } ?: name.trim().split(' ').filter { it.firstOrNull()?.isLetter() == true }.take(2).joinToString("") { it.take(1).uppercase() }.takeIf { kind == AccountKind.BANK || kind == AccountKind.DIGITAL_WALLET }
    if (mark.isNullOrEmpty()) Icon(when (kind) { AccountKind.CASH -> Icons.Outlined.Payments; AccountKind.CREDIT_CARD -> Icons.Outlined.CreditCard; AccountKind.BROKER -> Icons.AutoMirrored.Outlined.ShowChart; else -> Icons.Outlined.AccountBalance }, null, Modifier.size(20.dp))
    else CompactText { Text(mark, fontSize = if (mark.length > 2) 12.sp else 14.sp, fontWeight = FontWeight.Bold) }
}

@Composable
fun InstitutionChips(selected: Set<String>, pick: (Institution?) -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val cash = Institution(stringResource(R.string.kind_cash), AccountKind.CASH, "")
    (listOf(cash) + Institutions).forEach { i -> FilterChip(i.name in selected, { pick(i) }, { Text(i.name) }, Modifier.heightIn(min = 48.dp)) }
    FilterChip(false, { pick(null) }, { Text(stringResource(R.string.other_bank)) }, Modifier.heightIn(min = 48.dp))
}

/** People are round, accounts are square and things with a weight are weights. */
@Composable
fun PersonMark(name: String) = Box(Modifier.size(40.dp).clip(androidx.compose.foundation.shape.CircleShape).background(LocalAccents.current.tile).clearAndSetSemantics { }, Alignment.Center) { CompactText { Text(name.trim().take(1).uppercase(), fontSize = 17.sp, fontWeight = FontWeight.Bold) } }
