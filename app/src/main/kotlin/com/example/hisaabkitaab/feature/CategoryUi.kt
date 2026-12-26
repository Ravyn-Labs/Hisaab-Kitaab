package com.example.hisaabkitaab.feature

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.data.local.CategoryDirection
import com.example.hisaabkitaab.data.local.CategoryEntity

/** Every category in one place, over the entry being written: search, choose, create, rename or archive. What was typed underneath is never touched. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategorySheet(vm: LedgerViewModel, all: List<CategoryEntity>, direction: CategoryDirection, selected: String?, recent: Map<String, Long>, close: () -> Unit, pick: (String) -> Unit) {
    var search by rememberSaveable { mutableStateOf("") }
    var editing by remember { mutableStateOf<CategoryEntity?>(null) }
    var creating by rememberSaveable { mutableStateOf(false) }
    val list = all.filter { it.direction == direction && !it.archived }
    val typed = search.trim()
    val shown = list.filter { it.name.contains(typed, true) }.sortedByDescending { recent[it.id] ?: 0 }
    ModalBottomSheet(close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.imePadding().padding(horizontal = 20.dp)) {
            Text(stringResource(R.string.choose_category), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            OutlinedTextField(search, { search = it.take(60) }, Modifier.fillMaxWidth().padding(vertical = 10.dp), label = { Text(stringResource(R.string.search_categories)) }, leadingIcon = { Icon(Icons.Outlined.Search, null) }, singleLine = true)
            LazyColumn(Modifier.weight(1f, fill = false), contentPadding = PaddingValues(bottom = 24.dp)) {
                item { Row(Modifier.fillMaxWidth().clickableRow { creating = true }.heightIn(min = 52.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Add, null, tint = MaterialTheme.colorScheme.primary)
                    Text(if (typed.isNotEmpty() && list.none { it.name.equals(typed, true) }) stringResource(R.string.create_named, typed) else stringResource(R.string.create_category), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold) } }
                items(shown, key = { it.id }) { c ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f).clickableRow { pick(c.id) }.heightIn(min = 52.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                            Icon(categoryIcon(c.id), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(c.name, Modifier.weight(1f), fontWeight = if (c.id == selected) FontWeight.SemiBold else FontWeight.Normal)
                            if (c.id == selected) Icon(Icons.Outlined.Check, stringResource(R.string.chosen))
                        }
                        IconButton({ editing = c }) { Icon(Icons.Outlined.Edit, stringResource(R.string.edit_named, c.name)) }
                    }
                }
            }
        }
    }
    if (creating) NameDialog(R.string.create_category, if (list.none { it.name.equals(typed, true) }) typed else "", { creating = false }, { n -> all.any { it.direction == direction && it.name.equals(n.trim(), true) } }) { n -> creating = false; vm.addCategory(n, direction, null) { pick(it) } }
    editing?.let { c ->
        var name by remember(c.id) { mutableStateOf(c.name) }
        val taken = all.any { it.id != c.id && it.direction == c.direction && it.parentId == c.parentId && it.name.equals(name.trim(), true) }
        AlertDialog({ editing = null }, { TextButton({ vm.renameCategory(c.id, name); editing = null }, enabled = name.isNotBlank() && !taken) { Text(stringResource(R.string.save)) } },
            dismissButton = { TextButton({ vm.archiveCategory(c.id, true); editing = null }) { Text(stringResource(R.string.archive)) } }, title = { Text(stringResource(R.string.edit_named, c.name)) }, text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(name, { name = it.take(60) }, label = { Text(stringResource(R.string.account_name)) }, singleLine = true, isError = taken, supportingText = if (taken) ({ Text(stringResource(R.string.name_taken)) }) else null)
                    Text(stringResource(R.string.archive_category_help), style = MaterialTheme.typography.bodyMedium)
                } })
    }
}
