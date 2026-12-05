package com.tinhcd.myesalesmanager.feature.workplan

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Assignment
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.automirrored.filled.EventNote
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.StickyNote2
import androidx.compose.material.icons.filled.AddTask
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.Warehouse
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tinhcd.myesalesmanager.R
import com.tinhcd.myesalesmanager.core.ui.GridEntry
import com.tinhcd.myesalesmanager.core.ui.MenuGrid
import com.tinhcd.myesalesmanager.core.ui.MenuIcon
import com.tinhcd.myesalesmanager.core.ui.tileColor

/** Where an entry on the tasks tab leads; null for one not built yet. */
enum class TaskTarget { TEAM_PLANS, MY_PLANS, ASSIGN, WORK_WITH, ROUTES, EDAC, NOTES, STOCK, SALES_FOCUS, EDIT_CUSTOMERS, TARGETS }

private data class TaskEntry(
    @StringRes val title: Int,
    val icon: ImageVector,
    val target: TaskTarget?,
)

/**
 * The legacy app's "Công việc" sheet, as a tab. Entries for the later phases are
 * listed but disabled, so the supervisor sees where things will live.
 */
private val entries = listOf(
    TaskEntry(R.string.mg_314, Icons.AutoMirrored.Filled.Assignment, TaskTarget.TEAM_PLANS),
    TaskEntry(R.string.mg_316, Icons.AutoMirrored.Filled.EventNote, TaskTarget.MY_PLANS),
    TaskEntry(R.string.task_assign_new, Icons.Default.AddTask, TaskTarget.ASSIGN),
    TaskEntry(R.string.mg_320, Icons.AutoMirrored.Filled.DirectionsWalk, TaskTarget.WORK_WITH),
    TaskEntry(R.string.task_routes, Icons.Default.Route, TaskTarget.ROUTES),
    TaskEntry(R.string.mg_67, Icons.Default.School, TaskTarget.EDAC),
    TaskEntry(R.string.personal_notes, Icons.AutoMirrored.Filled.StickyNote2, TaskTarget.NOTES),
    TaskEntry(R.string.mg_155, Icons.Default.Star, TaskTarget.SALES_FOCUS),
    TaskEntry(R.string.mg_162, Icons.Default.Warehouse, TaskTarget.STOCK),
    TaskEntry(R.string.mg_166, Icons.Default.Storefront, TaskTarget.EDIT_CUSTOMERS),
    TaskEntry(R.string.mg_284, Icons.Default.Flag, TaskTarget.TARGETS),
)

@Composable
fun TasksMenu(onOpen: (TaskTarget) -> Unit) {
    MenuGrid(
        entries = entries.map { GridEntry(stringResource(it.title), it.icon, enabled = it.target != null) },
        onClick = { entries[it].target?.let(onOpen) },
    )
}
