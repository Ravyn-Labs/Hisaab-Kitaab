package com.example.hisaabkitaab.feature

import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.res.stringResource
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.data.local.AccountBalance
import com.example.hisaabkitaab.domain.ledger.AccountKind
import kotlinx.coroutines.launch
import java.time.LocalDate

/** The dates worth offering, as epoch days. Wider ranges only make mistakes easy. */
object DayLimits {
    /** One month ahead is enough to note something already arranged; anything regular belongs in regular items. */
    fun entryMax(today: LocalDate = LocalDate.now()) = today.plusMonths(1).toEpochDay()
    fun entryMin(today: LocalDate = LocalDate.now()) = today.minusYears(10).toEpochDay()
    /** Trips, yearly bills and saving plans. */
    fun planMax(today: LocalDate = LocalDate.now()) = today.plusYears(1).toEpochDay()
}

/**
 * Goes around what scrolls inside a sheet. When a swipe up reaches the end of the content, the speed that is left would otherwise
 * lift the whole sheet and let it spring back, which looks like shaking. Swiping down still closes the sheet.
 */
fun Modifier.staysInside() = nestedScroll(object : NestedScrollConnection {
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) = if (available.y < 0) Offset(0f, available.y) else Offset.Zero
    override suspend fun onPostFling(consumed: Velocity, available: Velocity) = if (available.y < 0) Velocity(0f, available.y) else Velocity.Zero
})

/** A form that asks before throwing away what was typed, however it is dismissed. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FormSheet(changed: Boolean, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val dirty by rememberUpdatedState(changed)
    var asking by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = { v -> if (v == SheetValue.Hidden && dirty) { asking = true; false } else true })
    ModalBottomSheet({ if (dirty) asking = true else onDismiss() }, sheetState = state) { Box(Modifier.staysInside()) { content() } }
    val keep: () -> Unit = { asking = false; scope.launch { state.show() } }
    if (asking) AlertDialog(keep, { TextButton(keep) { Text(stringResource(R.string.keep_editing)) } }, dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.discard), color = androidx.compose.material3.MaterialTheme.colorScheme.error) } },
        title = { Text(stringResource(R.string.discard_title)) }, text = { Text(stringResource(R.string.discard_body)) })
}

/** Notes under a form about things that are possible but probably not meant. They never block saving. */
@Composable
fun EntryNotes(account: AccountBalance?, leaving: Long?, epochDay: Long) {
    if (account == null) return
    val style = MaterialTheme.typography.bodyMedium; val color = MaterialTheme.colorScheme.onSurfaceVariant
    val physical = account.kind == AccountKind.CASH || account.kind == AccountKind.DIGITAL_WALLET
    if (physical && leaving != null && leaving > account.balanceMinor) Text(stringResource(R.string.more_than_held, account.name, money(account.balanceMinor)), style = style, color = MaterialTheme.colorScheme.error)
    if (account.openedDay != null && epochDay < account.openedDay) Text(stringResource(R.string.before_opening, account.name, shortDate(account.openedDay)), style = style, color = color)
}
