package com.example.hisaabkitaab.feature

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.core.ui.LocalAccents
import com.example.hisaabkitaab.data.repository.AddType
import kotlinx.coroutines.launch

/** Everything that can be added, over a dimmed Home. The sheet is gone before the next thing opens, so there is never one on top of another. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddMenu(close: () -> Unit, onType: (AddType) -> Unit, onMore: (MoreKind) -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true); val scope = rememberCoroutineScope()
    var lending by rememberSaveable { mutableStateOf(false) }; var leaving by remember { mutableStateOf(false) }
    // A second tap while it slides away does nothing.
    fun go(then: () -> Unit) { if (!leaving) { leaving = true; scope.launch { state.hide() }.invokeOnCompletion { then() } } }
    val a = LocalAccents.current
    ModalBottomSheet(close, sheetState = state, containerColor = MaterialTheme.colorScheme.surfaceContainerLowest) {
        BackHandler(lending) { lending = false }
        Column(Modifier.staysInside().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 16.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
                if (lending) IconButton({ lending = false }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back)) }
                Text(stringResource(if (lending) R.string.lend_or_borrow else R.string.add), Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Box(Modifier.size(48.dp).clip(CircleShape).background(a.tile).clickableRow { go(close) }, Alignment.Center) { Icon(Icons.Outlined.Close, stringResource(R.string.close_menu), Modifier.size(20.dp)) }
            }
            if (lending) listOf(MoreKind.LEND to R.string.hint_lent, MoreKind.BORROW to R.string.hint_borrowed, MoreKind.GOT_BACK to R.string.hint_got_back, MoreKind.PAID_BACK to R.string.hint_paid_back).forEachIndexed { i, (kind, hint) ->
                Line(if (kind.moneyIn) Icons.Outlined.SouthWest else Icons.Outlined.NorthEast, kind.label, hint, i > 0) { go { onMore(kind) } } }
            else {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp).height(IntrinsicSize.Min), Arrangement.spacedBy(10.dp)) {
                    Tile(Icons.Outlined.NorthEast, R.string.expense, a.spendingTint, a.spending, Modifier.weight(1f)) { go { onType(AddType.EXPENSE) } }
                    Tile(Icons.Outlined.SouthWest, R.string.receive, a.incomeTint, a.income, Modifier.weight(1f)) { go { onType(AddType.INCOME) } }
                }
                Line(Icons.Outlined.SwapHoriz, R.string.transfer, R.string.hint_transfer, false) { go { onType(AddType.TRANSFER) } }
                Line(Icons.Outlined.Group, R.string.split_bill, R.string.hint_split, true) { go { onMore(MoreKind.SPLIT) } }
                Line(Icons.Outlined.Handshake, R.string.lend_or_borrow, R.string.hint_lend, true) { lending = true }
                Line(Icons.AutoMirrored.Outlined.Undo, R.string.type_refund, R.string.hint_refund, true) { go { onMore(MoreKind.REFUND) } }
            }
        }
    }
}

@Composable
private fun Tile(icon: ImageVector, label: Int, fill: Color, ink: Color, modifier: Modifier, onClick: () -> Unit) { val touch = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }; val h = haptics()
    Column(modifier.gives(touch).fillMaxHeight().heightIn(min = 124.dp).clip(RoundedCornerShape(16.dp)).background(fill).clickable(touch, androidx.compose.foundation.LocalIndication.current, role = androidx.compose.ui.semantics.Role.Button) { h.tick(); onClick() }.padding(16.dp), Arrangement.SpaceBetween) {
        Icon(icon, null, Modifier.size(28.dp), ink); Text(stringResource(label), color = ink, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
    } }

@Composable
private fun Line(icon: ImageVector, label: Int, hint: Int, rule: Boolean, onClick: () -> Unit) = Column {
    if (rule) HorizontalDivider(color = LocalAccents.current.rule)
    Row(Modifier.fillMaxWidth().clickableRow(onClick).heightIn(min = 64.dp).padding(vertical = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(24.dp), MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f)) { Text(stringResource(label), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold); Text(stringResource(hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
