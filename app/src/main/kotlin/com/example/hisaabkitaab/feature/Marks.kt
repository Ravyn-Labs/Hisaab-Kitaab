package com.example.hisaabkitaab.feature

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.hisaabkitaab.core.time.Period
import com.example.hisaabkitaab.core.ui.LocalAccents
import androidx.compose.foundation.shape.RoundedCornerShape
import com.example.hisaabkitaab.data.local.ActivityRow
import com.example.hisaabkitaab.data.local.CategoryEntity
import com.example.hisaabkitaab.domain.capture.AlertKind
import com.example.hisaabkitaab.domain.capture.Direction
import com.example.hisaabkitaab.domain.ledger.EntryType
import com.example.hisaabkitaab.domain.scale.*
import java.time.LocalDate

/** The tile behind an icon. Tools and settings have none. */
@Composable
fun Mark(icon: ImageVector, fill: Color = LocalAccents.current.tile) = Box(Modifier.size(42.dp).background(fill, RoundedCornerShape(14.dp)), Alignment.Center) { Icon(icon, null, Modifier.size(20.dp), MaterialTheme.colorScheme.onSurface) }

/** Every category by name, so a list of entries can show what each one was for. */
val LocalCategories = staticCompositionLocalOf<Map<String, CategoryEntity>> { emptyMap() }

val LocalCategoriesById = staticCompositionLocalOf<Map<String, CategoryEntity>> { emptyMap() }

private val Words = listOf("food" to Icons.Outlined.Restaurant, "lunch" to Icons.Outlined.Restaurant, "canteen" to Icons.Outlined.Restaurant, "chai" to Icons.Outlined.LocalCafe, "coffee" to Icons.Outlined.LocalCafe, "snack" to Icons.Outlined.LocalCafe,
    "bus" to Icons.Outlined.DirectionsBus, "fuel" to Icons.Outlined.LocalGasStation, "petrol" to Icons.Outlined.LocalGasStation, "ride" to Icons.Outlined.DirectionsCar, "rent" to Icons.Outlined.HomeWork, "hostel" to Icons.Outlined.HomeWork,
    "book" to Icons.AutoMirrored.Outlined.MenuBook, "fee" to Icons.Outlined.School, "print" to Icons.Outlined.Print, "game" to Icons.Outlined.SportsEsports, "sport" to Icons.Outlined.SportsSoccer, "gym" to Icons.Outlined.FitnessCenter, "cloth" to Icons.Outlined.Checkroom,
    "phone" to Icons.Outlined.PhoneAndroid, "internet" to Icons.Outlined.Wifi, "gift" to Icons.Outlined.CardGiftcard, "zakat" to Icons.Outlined.VolunteerActivism, "sadqa" to Icons.Outlined.VolunteerActivism, "charity" to Icons.Outlined.VolunteerActivism, "pet" to Icons.Outlined.Pets, "medic" to Icons.Outlined.MedicalServices, "travel" to Icons.Outlined.Flight)

/** One the user made gets an icon from its name, or failing that from its group. */
fun categoryIcon(c: CategoryEntity?): ImageVector = if (c == null) Icons.Outlined.Group else if (c.id.contains('-')) Words.find { c.name.contains(it.first, true) }?.second ?: categoryIcon(c.parentId ?: "own") else categoryIcon(c.id)

@Composable
fun entryIcon(r: ActivityRow): ImageVector = when (r.type) {
    EntryType.EXPENSE, EntryType.INCOME -> LocalCategories.current[r.categoryName]?.let { categoryIcon(it) } ?: if (r.type == EntryType.INCOME) Icons.Outlined.Payments else Icons.AutoMirrored.Outlined.ReceiptLong
    EntryType.TRANSFER, EntryType.CARD_PAYMENT -> Icons.Outlined.SwapHoriz; EntryType.REFUND -> Icons.AutoMirrored.Outlined.Undo
    EntryType.OPENING, EntryType.ADJUSTMENT -> Icons.Outlined.Tune; EntryType.SHARED_EXPENSE -> Icons.Outlined.Group; else -> Icons.Outlined.Handshake
}

fun alertIcon(kind: AlertKind, direction: Direction?): ImageVector = when (kind) {
    AlertKind.ATM -> Icons.Outlined.LocalAtm; AlertKind.SALARY -> Icons.Outlined.Payments; AlertKind.REFUND -> Icons.AutoMirrored.Outlined.Undo; AlertKind.FEE -> Icons.AutoMirrored.Outlined.ReceiptLong
    AlertKind.CARD_BILL -> Icons.Outlined.CreditCard; AlertKind.BROKER -> Icons.AutoMirrored.Outlined.ShowChart
    else -> if (direction == Direction.CREDIT) Icons.Outlined.SouthWest else if (direction == Direction.DEBIT) Icons.Outlined.NorthEast else Icons.Outlined.QuestionMark
}

/** The scale by itself, for a place with nothing on it yet. It really is empty, or balanced when there is nothing left to do. */
@Composable
fun StillScale(balanced: Boolean, modifier: Modifier = Modifier) {
    val scale = remember { Tarazu() }; val period = remember { Period.monthly(LocalDate.now()) }
    val weights = remember(balanced) { period to if (balanced) listOf(Weight("a", Side.INCOME, 6_000_000, "a"), Weight("b", Side.SPENDING, 6_000_000, "b")) else emptyList() }
    Box(modifier.clearAndSetSemantics { }) { Scale(scale, weights, null, false, null, "") { } }
}

/** A place with nothing in it: the empty scale, what is missing, and the one thing to do about it. */
@Composable
fun Empty(text: String, action: String? = null, balanced: Boolean = false, onClick: () -> Unit = {}) = Column(Modifier.fillMaxWidth().padding(vertical = 20.dp), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
    StillScale(balanced, Modifier.width(210.dp))
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    if (action != null) FilledTonalButton(onClick, Modifier.heightIn(min = 48.dp)) { Icon(Icons.Outlined.Add, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text(action) }
}
