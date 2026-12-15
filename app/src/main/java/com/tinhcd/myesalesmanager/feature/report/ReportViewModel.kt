package com.tinhcd.myesalesmanager.feature.report

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.tinhcd.myesalesmanager.R
import com.tinhcd.myesalesmanager.core.paging.OffsetPagingSource
import com.tinhcd.myesalesmanager.core.ui.AppStrings
import com.tinhcd.myesalesmanager.core.ui.todayVn
import com.tinhcd.myesalesmanager.domain.DataResult
import com.tinhcd.myesalesmanager.domain.model.OrderRow
import com.tinhcd.myesalesmanager.domain.model.OrdersReport
import com.tinhcd.myesalesmanager.domain.model.PeriodKind
import com.tinhcd.myesalesmanager.domain.model.PlacePick
import com.tinhcd.myesalesmanager.domain.model.ReportData
import com.tinhcd.myesalesmanager.domain.model.ReportKind
import com.tinhcd.myesalesmanager.domain.model.ReportPeriod
import com.tinhcd.myesalesmanager.domain.model.StaffDayPhotos
import com.tinhcd.myesalesmanager.domain.model.TeamMember
import com.tinhcd.myesalesmanager.domain.model.branchIds
import com.tinhcd.myesalesmanager.domain.repository.AuthRepository
import com.tinhcd.myesalesmanager.domain.repository.ReportRepository
import com.tinhcd.myesalesmanager.feature.approval.toMessage
import com.tinhcd.myesalesmanager.navigation.Destination
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

/** Ready-made windows for the range reports; the legacy screens offered the same few. */
enum class RangePreset(val viLabel: String) {
    THIS_MONTH("Tháng này"),
    LAST_MONTH("Tháng trước"),
    LAST_7("7 ngày"),
    LAST_30("30 ngày"),
    ;

    fun resolve(today: LocalDate): Pair<LocalDate, LocalDate> = when (this) {
        THIS_MONTH -> today.withDayOfMonth(1) to today
        LAST_MONTH -> today.withDayOfMonth(1).minusMonths(1).let { it to it.plusMonths(1).minusDays(1) }
        LAST_7 -> today.minusDays(6) to today
        LAST_30 -> today.minusDays(29) to today
    }
}

data class ReportState(
    val kind: ReportKind,
    val salespersonId: String? = null,
    val supervisorId: String? = null,
    val place: PlacePick? = null,
    val team: List<TeamMember> = emptyList(),
    val supervisors: List<TeamMember> = emptyList(),
    /** The day (DAY reports) or any day of the month (MONTH reports). */
    val anchor: LocalDate = todayVn(),
    /** RANGE reports: the window picked on the filter page, this month so far until then. */
    val rangeFrom: LocalDate = todayVn().withDayOfMonth(1),
    val rangeTo: LocalDate = todayVn(),
    val data: ReportData? = null,
    val loading: Boolean = true,
    val error: String? = null,
    /** The next page of orders, or every page before an export. */
    val loadingMore: Boolean = false,
    /** The photo sheet, while it is open. */
    val photos: PhotoSheet? = null,
) {
    val period: ReportPeriod
        get() = when (kind.period) {
            PeriodKind.DAY -> ReportPeriod(anchor.toString(), anchor.toString())
            PeriodKind.MONTH -> anchor.withDayOfMonth(1).let {
                ReportPeriod(it.toString(), it.plusMonths(1).minusDays(1).toString())
            }
            PeriodKind.RANGE -> ReportPeriod(rangeFrom.toString(), rangeTo.toString())
        }
}

/** One rep's photos for the report's day, optionally narrowed to one outlet. */
data class PhotoSheet(
    val name: String,
    val customerCode: String? = null,
    val loading: Boolean = true,
    val data: StaffDayPhotos? = null,
    val error: String? = null,
)

@HiltViewModel
class ReportViewModel @Inject constructor(
    private val strings: AppStrings,
    savedState: SavedStateHandle,
    private val repository: ReportRepository,
    auth: AuthRepository,
) : ViewModel() {

    private val _state =
        MutableStateFlow(ReportState(kind = ReportKind.of(savedState.toRoute<Destination.Report>().kind)))
    val state: StateFlow<ReportState> = _state.asStateFlow()

    private var job: Job? = null

    /** The filters the order list was last asked for, numbered so a refresh with the same ones still starts over. */
    private val orderQuery = MutableStateFlow<Pair<ReportState, Int>?>(null)

    /**
     * Báo cáo đơn hàng's rows, a page at a time as the list is scrolled. Used to
     * be a "Xem thêm" button under each fifty; the header still comes from
     * [refresh], which is where the totals and counts are.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val orderRows: Flow<PagingData<OrderRow>> = orderQuery.filterNotNull()
        .flatMapLatest { (s, _) ->
            Pager(PagingConfig(pageSize = ORDER_PAGE, initialLoadSize = ORDER_PAGE, enablePlaceholders = false)) {
                OffsetPagingSource { offset, limit ->
                    when (val r = nextPage(s, offset, limit)) {
                        is DataResult.Success -> r.data.items
                        is DataResult.Failure -> throw IllegalStateException(r.error.toMessage(strings))
                    }
                }
            }.flow
        }
        .cachedIn(viewModelScope)
    private var photoJob: Job? = null

    init {
        viewModelScope.launch { auth.team.collect { t -> _state.update { it.copy(team = t) } } }
        viewModelScope.launch { auth.supervisors.collect { s -> _state.update { it.copy(supervisors = s) } } }
        refresh()
    }

    fun refresh() {
        val s = _state.value
        if (s.kind == ReportKind.ORDERS) orderQuery.update { s to (it?.second ?: 0) + 1 }
        job?.cancel()
        job = viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            when (val r = repository.load(s.kind, s.period, s.salespersonId, s.supervisorId, s.place.branchIds(s.team + s.supervisors))) {
                is DataResult.Success -> _state.update { it.copy(loading = false, data = r.data) }
                is DataResult.Failure -> _state.update { it.copy(loading = false, error = r.error.toMessage(strings)) }
            }
        }
    }

    /**
     * The report as it should go out: for orders, every page, not just the ones
     * scrolled to. Hands null to [onReady] if a page could not be fetched.
     */
    fun forExport(onReady: (ReportData?) -> Unit) {
        val s = _state.value
        val data = s.data ?: return onReady(null)
        if (data !is OrdersReport || data.items.size >= data.total) return onReady(data)
        viewModelScope.launch {
            _state.update { it.copy(loadingMore = true) }
            var all: OrdersReport = data
            while (all.items.size < all.total) {
                val r = nextPage(s, all.items.size)
                if (r !is DataResult.Success || r.data.items.isEmpty()) {
                    _state.update { it.copy(loadingMore = false) }
                    return@launch onReady(null)
                }
                all = all.copy(items = all.items + r.data.items)
            }
            _state.update { it.copy(loadingMore = false, data = all) }
            onReady(all)
        }
    }

    private suspend fun nextPage(s: ReportState, offset: Int, limit: Int = 50) =
        repository.moreOrders(s.period, s.salespersonId, s.supervisorId, s.place.branchIds(s.team + s.supervisors), offset, limit)

    /** Opens the photo sheet for [salespersonId] on the day on screen. */
    fun openPhotos(salespersonId: String, name: String, customerCode: String? = null) {
        photoJob?.cancel()
        _state.update { it.copy(photos = PhotoSheet(name, customerCode)) }
        val date = _state.value.anchor.toString()
        photoJob = viewModelScope.launch {
            when (val r = repository.photos(salespersonId, date)) {
                is DataResult.Success -> _state.update { it.copy(photos = it.photos?.copy(loading = false, data = r.data)) }
                is DataResult.Failure -> _state.update {
                    it.copy(photos = it.photos?.copy(loading = false, error = r.error.toMessage(strings)))
                }
            }
        }
    }

    fun closePhotos() {
        photoJob?.cancel()
        _state.update { it.copy(photos = null) }
    }

    fun selectSalesperson(id: String?) {
        _state.update { it.copy(salespersonId = id) }
        refresh()
    }

    fun selectSupervisor(id: String?) {
        _state.update { it.copy(supervisorId = id, salespersonId = null) }
        refresh()
    }

    /** A region, area or distributor; the supervisor and rep picked below it are let go. */
    fun selectPlace(place: PlacePick?) {
        _state.update { it.copy(place = place, supervisorId = null, salespersonId = null) }
        refresh()
    }

    /**
     * The period chosen on the filter page: a day, any day of a month, or a
     * from–to window, by the report's kind. Never past today.
     */
    fun applyPeriod(anchor: LocalDate, from: LocalDate, to: LocalDate) {
        val today = todayVn()
        if (anchor.isAfter(today) || to.isAfter(today) || from.isAfter(to)) return
        _state.update { it.copy(anchor = anchor, rangeFrom = from, rangeTo = to) }
        refresh()
    }
}

/** Rows per page of Báo cáo đơn hàng. */
private const val ORDER_PAGE = 30
