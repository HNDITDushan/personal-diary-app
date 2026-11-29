package com.personal.mydiary.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.vector.ImageVector
import com.personal.mydiary.data.TxnKind
import com.personal.mydiary.ui.PlaceEditor
import com.personal.mydiary.ui.TaskEditor
import androidx.compose.material.icons.outlined.DirectionsRun
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.personal.mydiary.data.DiaryEntry
import com.personal.mydiary.data.EntryType
import com.personal.mydiary.diaryApp
import com.personal.mydiary.ui.DiaryScaffold
import com.personal.mydiary.ui.EmptyState
import com.personal.mydiary.ui.EntryEditor
import com.personal.mydiary.ui.InfoCard
import com.personal.mydiary.ui.SectionTitle
import com.personal.mydiary.ui.label
import com.personal.mydiary.util.dayFormat
import com.personal.mydiary.util.epochDayToDate
import com.personal.mydiary.util.timeRangeLabel
import com.personal.mydiary.util.timeFormat
import com.personal.mydiary.util.today
import java.time.YearMonth

private val diaryTabs = listOf(
    EntryType.ACTIVITY to "Activities",
    EntryType.MEMORY to "Memories",
    EntryType.GOOD_DEED to "Good deeds",
)

@Composable
fun DiaryScreen() {
    val app = diaryApp()
    // Tab 0 is the timeline of everything; the others list one kind of entry.
    var tab by rememberSaveable { mutableStateOf(0) }
    val type = diaryTabs[(tab - 1).coerceAtLeast(0)].first
    val entries by remember(type) { app.db.entries().observeByType(type.name) }.collectAsState(initial = emptyList())
    var adding by remember { mutableStateOf(false) }
    // The timeline holds every kind of thing, so its add button asks which one.
    var choosing by remember { mutableStateOf(false) }
    var addKind by remember { mutableStateOf<AddKind?>(null) }
    var editing by remember { mutableStateOf<DiaryEntry?>(null) }

    DiaryScaffold(
        title = "Diary",
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { if (tab == 0) choosing = true else adding = true },
                icon = { Icon(Icons.Filled.Add, null) },
                text = { Text(if (tab == 0) "Add" else "Add ${type.label.lowercase()}") },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding)) {
            PrimaryScrollableTabRow(selectedTabIndex = tab, edgePadding = 8.dp) {
                (listOf("Timeline") + diaryTabs.map { it.second }).forEachIndexed { i, title ->
                    Tab(selected = tab == i, onClick = { tab = i }, text = { Text(title) })
                }
            }
            if (tab == 0) {
                TimelineView()
            } else if (entries.isEmpty()) {
                val (icon, text) = when (type) {
                    EntryType.ACTIVITY -> Icons.Outlined.DirectionsRun to "Record what you did today."
                    EntryType.MEMORY -> Icons.Outlined.AutoAwesome to "Save moments you want to remember."
                    EntryType.GOOD_DEED -> Icons.Outlined.Favorite to "Note the ways you helped others. At month end you'll see them all."
                }
                EmptyState(icon, text)
            } else {
                val grouped = entries.groupBy { it.date }
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (type == EntryType.GOOD_DEED) {
                        item { GoodDeedSummary(entries) }
                    }
                    grouped.forEach { (date, dayEntries) ->
                        item(key = "h$date") { SectionTitle(date.epochDayToDate().format(dayFormat)) }
                        items(dayEntries, key = { it.id }) { e ->
                            CompactRow(
                                emoji = entryEmoji(e.type),
                                headline = e.title,
                                supporting = listOf(e.details, e.people.takeIf { it.isNotBlank() }?.let { "👥 $it" }.orEmpty())
                                    .filter { it.isNotBlank() }.joinToString("\n"),
                                trailing = timeRangeLabel(e.time, e.endTime),
                                onClick = { editing = e },
                            )
                        }
                    }
                }
            }
        }
    }

    if (adding) EntryEditor(type, null, { adding = false })
    if (choosing) AddChooser(onPick = { choosing = false; addKind = it }, onDismiss = { choosing = false })
    when (val k = addKind) {
        is AddKind.Entry -> EntryEditor(k.type, null, { addKind = null })
        AddKind.Task -> TaskEditor(null) { addKind = null }
        AddKind.Expense -> TxnEditor(null, TxnKind.EXPENSE) { addKind = null }
        AddKind.Income -> TxnEditor(null, TxnKind.INCOME) { addKind = null }
        AddKind.Place -> PlaceEditor(null) { addKind = null }
        null -> {}
    }
    editing?.let { EntryEditor(it.type, it, { editing = null }) }
}

@Composable
private fun GoodDeedSummary(entries: List<DiaryEntry>) {
    val month = YearMonth.from(today())
    val thisMonth = entries.count { YearMonth.from(it.date.epochDayToDate()) == month }
    InfoCard {
        Text("💛 $thisMonth good deed${if (thisMonth == 1) "" else "s"} this month", style = MaterialTheme.typography.titleMedium)
        Text(
            "${entries.size} in total. Every bit of help counts!",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private sealed interface AddKind {
    data class Entry(val type: EntryType) : AddKind
    data object Task : AddKind
    data object Expense : AddKind
    data object Income : AddKind
    data object Place : AddKind
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddChooser(onPick: (AddKind) -> Unit, onDismiss: () -> Unit) {
    val choices = listOf(
        Triple("Activity", Icons.Outlined.DirectionsRun, AddKind.Entry(EntryType.ACTIVITY)),
        Triple("Memory", Icons.Outlined.AutoAwesome, AddKind.Entry(EntryType.MEMORY)),
        Triple("Good deed", Icons.Outlined.Favorite, AddKind.Entry(EntryType.GOOD_DEED)),
        Triple("Task", Icons.Outlined.CheckCircle, AddKind.Task),
        Triple("Expense", Icons.Outlined.AccountBalanceWallet, AddKind.Expense),
        Triple("Income", Icons.Outlined.Savings, AddKind.Income),
        Triple("Place visited", Icons.Outlined.Place, AddKind.Place),
    )
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 16.dp)) {
            Text("Add to your diary", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            choices.forEach { (label, icon, kind) -> ChooserRow(label, icon) { onPick(kind) } }
        }
    }
}

@Composable
private fun ChooserRow(label: String, icon: ImageVector, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(16.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}
