package com.tinhcd.myesalesmanager.feature.dashboard

import androidx.activity.compose.ReportDrawnWhen
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tinhcd.myesalesmanager.R
import com.tinhcd.myesalesmanager.core.ui.AppStrings
import com.tinhcd.myesalesmanager.core.ui.ErrorBox
import com.tinhcd.myesalesmanager.core.ui.Kpi
import com.tinhcd.myesalesmanager.core.ui.KpiBar
import com.tinhcd.myesalesmanager.core.ui.KpiThresholds
import com.tinhcd.myesalesmanager.core.ui.PercentPill
import com.tinhcd.myesalesmanager.core.ui.SkeletonDashboard
import com.tinhcd.myesalesmanager.core.ui.StatTile
import com.tinhcd.myesalesmanager.core.ui.TeamFilter
import com.tinhcd.myesalesmanager.core.ui.compactMoney
import com.tinhcd.myesalesmanager.core.ui.formatDay
import com.tinhcd.myesalesmanager.core.ui.formatDong
import com.tinhcd.myesalesmanager.core.ui.theme.MyeSalesTheme
import com.tinhcd.myesalesmanager.core.ui.todayVn
import com.tinhcd.myesalesmanager.domain.DataResult
import com.tinhcd.myesalesmanager.domain.model.ChartRange
import com.tinhcd.myesalesmanager.domain.model.MemberFigures
import com.tinhcd.myesalesmanager.domain.model.PlacePick
import com.tinhcd.myesalesmanager.domain.model.TeamDashboard
import com.tinhcd.myesalesmanager.domain.model.TeamMember
import com.tinhcd.myesalesmanager.domain.model.branchIds
import com.tinhcd.myesalesmanager.domain.model.percent
import com.tinhcd.myesalesmanager.domain.repository.AuthRepository
import com.tinhcd.myesalesmanager.domain.repository.DashboardRepository
import com.tinhcd.myesalesmanager.feature.approval.toMessage
import com.tinhcd.myesalesmanager.feature.common.PreviewSamples
import com.tinhcd.myesalesmanager.feature.common.label
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

data class DashboardState(
    val date: LocalDate = todayVn(),
    val salespersonId: String? = null,
    val supervisorId: String? = null,
    val place: PlacePick? = null,
    val team: List<TeamMember> = emptyList(),
    val supervisors: List<TeamMember> = emptyList(),
    val range: ChartRange = ChartRange.THIS_WEEK,
    /** Head office's colour bands for achievement percentages. */
    val kpi: KpiThresholds = KpiThresholds(),
    val data: TeamDashboard? = null,
    val loading: Boolean = true,
    val error: String? = null,
)

@HiltViewModel
class DashboardViewModel @Inject constructor(
    private val strings: AppStrings,
    private val repository: DashboardRepository,
    auth: AuthRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(DashboardState())
    val state: StateFlow<DashboardState> = _state.asStateFlow()

    private var job: Job? = null

    init {
        viewModelScope.launch { auth.team.collect { t -> _state.update { it.copy(team = t) } } }
        viewModelScope.launch { auth.supervisors.collect { s -> _state.update { it.copy(supervisors = s) } } }
        viewModelScope.launch { auth.settings.collect { s -> _state.update { it.copy(kpi = KpiThresholds.from(s)) } } }
    }

    fun refresh() {
        val s = _state.value
        job?.cancel()
        job = viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            when (val r = repository.overview(s.date.toString(), s.salespersonId, s.supervisorId, s.place.branchIds(s.team + s.supervisors))) {
                is DataResult.Success -> _state.update { it.copy(loading = false, data = r.data) }
                is DataResult.Failure -> _state.update { it.copy(loading = false, error = r.error.toMessage(strings)) }
            }
        }
    }

    /** Never past today: there is nothing to show for a day that has not happened. */
    fun shiftDay(days: Long) {
        val next = _state.value.date.plusDays(days)
        if (next.isAfter(todayVn())) return
        _state.update { it.copy(date = next) }
        refresh()
    }

    fun today() {
        _state.update { it.copy(date = todayVn()) }
        refresh()
    }

    fun selectSalesperson(id: String?) {
        _state.update { it.copy(salespersonId = id) }
        refresh()
    }

    /** Narrows to one SS's reps; a rep picked from another SS is let go. */
    fun selectSupervisor(id: String?) {
        _state.update { it.copy(supervisorId = id, salespersonId = null) }
        refresh()
    }

    /** A region, area or distributor; the supervisor and rep picked below it are let go. */
    fun selectPlace(place: PlacePick?) {
        _state.update { it.copy(place = place, supervisorId = null, salespersonId = null) }
        refresh()
    }

    fun selectRange(range: ChartRange) = _state.update { it.copy(range = range) }
}

/**
 * Tab "Tổng quan". The team's day, the month against target, the sales line,
 * and the reps ranked by the month — the last being what a supervisor opens
 * this screen for. Legacy DashboardScreen (API_DashboardOverview_Manager).
 */
@Composable
fun DashboardTab(viewModel: DashboardViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    // Fully drawn once the team's figures are on screen: the startup benchmark
    // times this, not the first frame of the skeleton.
    ReportDrawnWhen { state.data != null }

    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose { }
    }

    DashboardContent(
        state = state,
        onRetry = viewModel::refresh,
        onShiftDay = viewModel::shiftDay,
        onToday = viewModel::today,
        onSupervisor = viewModel::selectSupervisor,
        onRep = viewModel::selectSalesperson,
        onPlace = viewModel::selectPlace,
        onRange = viewModel::selectRange,
    )
}

/** The tab drawn from its state alone: what the preview at the end of the file shows. */
@Composable
private fun DashboardContent(
    state: DashboardState,
    onRetry: () -> Unit,
    onShiftDay: (Long) -> Unit,
    onToday: () -> Unit,
    onSupervisor: (String?) -> Unit,
    onRep: (String?) -> Unit,
    onPlace: (PlacePick?) -> Unit,
    onRange: (ChartRange) -> Unit,
) {
    val data = state.data
    when {
        state.loading && data == null -> SkeletonDashboard()
        data == null -> ErrorBox(state.error ?: stringResource(R.string.mg_22), onRetry = onRetry)
        else -> LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { DayBar(state, onShiftDay, onToday) }
            item {
                TeamFilter(
                    supervisors = state.supervisors,
                    supervisorId = state.supervisorId,
                    onSupervisor = onSupervisor,
                    reps = state.team,
                    salespersonId = state.salespersonId,
                    onRep = onRep,
                    place = state.place,
                    onPlace = onPlace,
                )
            }
            item { TodayCard(data) }
            item { MonthCard(data, state.kpi) }
            if (data.productTargets.isNotEmpty()) item { ProductTargetsCard(data, state.kpi) }
            item { ChartCard(data, state.range, onRange) }
            if (state.salespersonId == null && data.members.isNotEmpty()) {
                item {
                    Text(
                        stringResource(R.string.mg_23),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
                items(data.members.withIndex().toList(), key = { it.value.id }) { (i, m) ->
                    MemberRow(i + 1, m, state.kpi, onClick = { onRep(m.id) })
                }
            }
        }
    }
}

@Composable
private fun DayBar(state: DashboardState, onShiftDay: (Long) -> Unit, onToday: () -> Unit) {
    val isToday = state.date == todayVn()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        IconButton(onClick = { onShiftDay(-1) }) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(R.string.mg_24))
        }
        Text(
            (if (isToday) stringResource(R.string.mg_25) else "") + formatDay(state.date),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        if (!isToday) TextButton(onClick = onToday) { Text(stringResource(R.string.mg_26)) }
        IconButton(onClick = { onShiftDay(1) }, enabled = !isToday) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(R.string.mg_27))
        }
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.semantics { heading() },
            )
            content()
        }
    }
}

@Composable
private fun TodayCard(d: TeamDashboard) {
    val t = d.today
    SectionCard(stringResource(R.string.mg_28)) {
        Text(formatDong(t.revenue), style = MaterialTheme.typography.headlineSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            StatTile(stringResource(R.string.mg_29), "${t.visitDone}/${t.visitPlanned}", Kpi.Blue, Modifier.weight(1f))
            StatTile(stringResource(R.string.mg_30), "${t.orderCount}", Kpi.Green, Modifier.weight(1f))
            StatTile(stringResource(R.string.mg_31), oneDecimal(t.skuPerOrder), Kpi.Orange, Modifier.weight(1f))
        }
        if (d.teamSize > 1) {
            Text(
                stringResource(R.string.mgt_7, t.activeReps, d.teamSize),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MonthCard(d: TeamDashboard, kpi: KpiThresholds) {
    val m = d.month
    SectionCard(stringResource(R.string.mg_32)) {
        KpiLine(stringResource(R.string.mg_33), compactMoney(m.revenue), m.revenueTarget?.let(::compactMoney), percent(m.revenue, m.revenueTarget), kpi)
        KpiLine(stringResource(R.string.mg_30), "${m.orderCount}", m.orderTarget?.toString(), percent(m.orderCount.toLong(), m.orderTarget?.toLong()), kpi)
        KpiLine(stringResource(R.string.mg_34), "${m.visitDone}", "${m.visitPlanned}", percent(m.visitDone.toLong(), m.visitPlanned.toLong()), kpi)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            StatTile("VPO", compactMoney(m.vpo), Kpi.Slate, Modifier.weight(1f))
            StatTile(stringResource(R.string.mg_31), oneDecimal(m.skuPerOrder), Kpi.Orange, Modifier.weight(1f))
            StatTile(stringResource(R.string.mg_35), "${m.newCustomers}", Kpi.Green, Modifier.weight(1f))
        }
    }
}

/**
 * The month's finer targets, by product group then by product (the legacy
 * DASHBOARD_SKU block), each against what the reps in view sold of it.
 */
@Composable
private fun ProductTargetsCard(d: TeamDashboard, kpi: KpiThresholds) {
    val (groups, products) = d.productTargets.partition { it.isGroup }
    SectionCard(stringResource(R.string.mg_36)) {
        if (groups.isNotEmpty()) TargetHeading(stringResource(R.string.mg_37))
        groups.forEach { t ->
            KpiLine(t.name, compactMoney(t.actual), compactMoney(t.target), t.achievement, kpi)
        }
        if (products.isNotEmpty()) TargetHeading(stringResource(R.string.mg_38))
        products.forEach { t ->
            KpiLine(t.name, compactMoney(t.actual), compactMoney(t.target), t.achievement, kpi)
        }
    }
}

@Composable
private fun TargetHeading(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/**
 * A month figure against its target, with the bar only when there is a target,
 * coloured by how far along it is in head office's bands.
 */
@Composable
private fun KpiLine(label: String, value: String, target: String?, pct: Int?, kpi: KpiThresholds) {
    val ramp = kpi.ramp(pct)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        // A flow, so that when the figure and the label cannot share a line (200%
        // font) the figure moves under it. In a row the label was squeezed to a few
        // letters a line: "Doa / nh / số".
        FlowRow(horizontalArrangement = Arrangement.End, itemVerticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (target != null) "$value / $target" else value,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                if (pct != null) {
                    Spacer(Modifier.width(8.dp))
                    PercentPill(pct, Kpi.ink(ramp))
                }
            }
        }
        if (pct != null) {
            KpiBar(pct / 100f, ramp)
        } else {
            Text(
                stringResource(R.string.mg_39),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ChartCard(d: TeamDashboard, range: ChartRange, onRange: (ChartRange) -> Unit) {
    SectionCard(stringResource(R.string.mg_40)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChartRange.entries.forEach { r ->
                FilterChip(selected = r == range, onClick = { onRange(r) }, label = { Text(r.label()) })
            }
        }
        val points = d.charts[range].orEmpty()
        Text(
            stringResource(R.string.mgt_8, formatDong(points.sumOf { it.actual })),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SalesTrendChart(points, Modifier.fillMaxWidth().height(180.dp))
    }
}

@Composable
private fun MemberRow(rank: Int, m: MemberFigures, kpi: KpiThresholds, onClick: () -> Unit) {
    val pct = m.achievement
    val ramp = kpi.ramp(pct)
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("$rank. ${m.name}", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (pct != null) PercentPill(pct, Kpi.ink(ramp))
            }
            Text(
                stringResource(R.string.mgt_9, compactMoney(m.monthRevenue)) +
                    (m.revenueTarget?.let { " / ${compactMoney(it)}" } ?: "") +
                    stringResource(R.string.mgt_10, m.monthOrders),
                style = MaterialTheme.typography.bodyLarge,
            )
            if (pct != null) KpiBar(pct / 100f, ramp)
            Text(
                stringResource(R.string.mgt_11, m.todayVisits, m.todayPlanned, m.todayOrders, compactMoney(m.todayRevenue)),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 2.2 → "2,2", 2.0 → "2": the decimal comma compactMoney already writes. */
private fun oneDecimal(value: Double): String =
    "%.1f".format(java.util.Locale.US, value).replace('.', ',').removeSuffix(",0")

@Preview
@Composable
private fun DashboardPreview() {
    MyeSalesTheme {
        Surface {
            DashboardContent(
                state = DashboardState(
                    date = PreviewSamples.day,
                    team = PreviewSamples.team,
                    data = PreviewSamples.dashboard,
                    loading = false,
                ),
                onRetry = {},
                onShiftDay = {},
                onToday = {},
                onSupervisor = {},
                onRep = {},
                onPlace = {},
                onRange = {},
            )
        }
    }
}
