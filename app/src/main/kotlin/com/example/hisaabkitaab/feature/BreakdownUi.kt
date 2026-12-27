package com.example.hisaabkitaab.feature

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.data.local.*
import com.example.hisaabkitaab.domain.ledger.AccountKind

/** Changed since it was last checked. On the day of the check itself new entries are expected, so that day says nothing. */
fun outdated(check: ReconciliationState?) = check?.stale == true && check.epochDay < java.time.LocalDate.now().toEpochDay()

/** An account whose balance cannot be relied on: never given, or changed since it was last checked. */
fun needsCheck(a: AccountBalance, check: ReconciliationState?) = !a.archived && (!a.known || outdated(check))

/** What the combined balance is made of, and what is deliberately not in it. The accounts always add up to the total above them. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BreakdownSheet(vm: LedgerViewModel, o: Overview, onAccount: (String) -> Unit, onWallets: () -> Unit, close: () -> Unit) {
    val checks by vm.reconciliations.collectAsStateWithLifecycle(); val funds by vm.funds.collectAsStateWithLifecycle(); val people by vm.people.collectAsStateWithLifecycle(); val brokers by vm.brokers.collectAsStateWithLifecycle()
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    ModalBottomSheet(close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.staysInside().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text(stringResource(R.string.combined_balance), Modifier.semantics { heading() }, color = soft)
            Text(money(o.liquid), style = MaterialTheme.typography.headlineMedium.merge(Tabular), fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.recorded_not_live), style = MaterialTheme.typography.bodySmall, color = soft)
            Spacer(Modifier.height(12.dp))
            // An archived account with money in it still counts, so it is shown rather than leaving the sum unexplained.
            o.accounts.filter { it.kind.isLiquid && (!it.archived || it.balanceMinor != 0L) }.forEach { a ->
                Row(Modifier.fillMaxWidth().clickableRow { onAccount(a.id) }.heightIn(min = 56.dp).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    InstitutionIcon(a.name, a.kind)
                    Column(Modifier.weight(1f)) { Text(a.name, style = MaterialTheme.typography.titleMedium)
                        if (a.known) Text(reconciliationText(checks[a.id]), style = MaterialTheme.typography.bodyMedium, color = if (needsCheck(a, checks[a.id])) MaterialTheme.colorScheme.error else soft) }
                    Text(if (a.known) money(a.balanceMinor) else stringResource(R.string.not_known), style = MaterialTheme.typography.titleMedium.merge(Tabular))
                }
            }
            val aside = funds.filter { !it.archived && it.kind == FundKind.PERSONAL && it.balanceMinor > 0 }; val held = funds.filter { it.kind == FundKind.HELD && it.balanceMinor > 0 }
            if (aside.isNotEmpty() || held.isNotEmpty()) { Part(R.string.inside_total)
                aside.forEach { LabelledAmount(stringResource(R.string.saved_for, it.name), money(it.balanceMinor)) }; held.forEach { LabelledAmount(stringResource(R.string.held_for, it.name), money(it.balanceMinor)) } }
            val later = o.accounts.filter { it.kind.isLiquid }.sumOf { it.laterMinor }; val owedToMe = people.sumOf { it.owesMe }; val iOwe = people.sumOf { it.iOwe }
            val cards = o.accounts.filter { it.kind == AccountKind.CREDIT_CARD && it.balanceMinor != 0L }; val broker = brokers.filter { it.cashMinor != 0L || it.transitMinor != 0L }
            if (later != 0L || owedToMe > 0 || iOwe > 0 || cards.isNotEmpty() || broker.isNotEmpty()) { Part(R.string.outside_total)
                cards.forEach { LabelledAmount(it.name, stringResource(if (it.balanceMinor < 0) R.string.x_owed else R.string.x_prepaid, money(Math.abs(it.balanceMinor)))) }
                broker.forEach { LabelledAmount(it.name, money(it.cashMinor + it.transitMinor)) }
                if (owedToMe > 0) LabelledAmount(stringResource(R.string.owed_to_you), money(owedToMe)); if (iOwe > 0) LabelledAmount(stringResource(R.string.you_owe_total), money(iOwe))
                if (later != 0L) LabelledAmount(stringResource(R.string.dated_later), (if (later < 0) "−" else "+") + money(Math.abs(later))) }
            Spacer(Modifier.height(16.dp))
            FilledTonalButton(onWallets, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.open_wallets)) }
        }
    }
}

@Composable private fun Part(title: Int) = Text(stringResource(title), Modifier.padding(top = 18.dp, bottom = 6.dp).semantics { heading() }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
