package com.tinhcd.myesalesmanager.feature.workplan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil3.compose.AsyncImage
import com.tinhcd.myesalesmanager.R
import com.tinhcd.myesalesmanager.core.ui.AppStrings
import com.tinhcd.myesalesmanager.core.ui.ErrorBox
import com.tinhcd.myesalesmanager.core.ui.LoadingBox
import com.tinhcd.myesalesmanager.core.ui.SubScreen
import com.tinhcd.myesalesmanager.core.ui.formatDateTime
import com.tinhcd.myesalesmanager.core.ui.formatWindow
import com.tinhcd.myesalesmanager.domain.DataResult
import com.tinhcd.myesalesmanager.domain.model.SessionState
import com.tinhcd.myesalesmanager.domain.model.WorkPlanDetail
import com.tinhcd.myesalesmanager.domain.model.WorkPlanStatus
import com.tinhcd.myesalesmanager.domain.repository.AuthRepository
import com.tinhcd.myesalesmanager.domain.repository.WorkPlanRepository
import com.tinhcd.myesalesmanager.feature.approval.DecisionButtons
import com.tinhcd.myesalesmanager.feature.approval.DecisionDialog
import com.tinhcd.myesalesmanager.feature.approval.LabeledLine
import com.tinhcd.myesalesmanager.feature.approval.PendingDecision
import com.tinhcd.myesalesmanager.feature.approval.toMessage
import com.tinhcd.myesalesmanager.feature.common.label
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Which confirmation is open: a ruling on a submitted plan, or calling one off. */
private const val CANCEL = "cancel"

/** The same dialog, for the manager's own plan: calling it off, or reporting it done. */
private const val OWN_CANCEL = "own-cancel"
private const val OWN_COMPLETE = "own-complete"

data class PlanDetailState(
    /** The signed-in manager, to tell their own plan from one below them. */
    val meId: String? = null,
    val loading: Boolean = true,
    val error: String? = null,
    val detail: WorkPlanDetail? = null,
    val pending: PendingDecision? = null,
    val cancelling: Boolean = false,
    val busy: Boolean = false,
    val message: String? = null,
)

@HiltViewModel(assistedFactory = WorkPlanDetailViewModel.Factory::class)
class WorkPlanDetailViewModel @AssistedInject constructor(
    private val strings: AppStrings,
    @Assisted private val id: String,
    private val repository: WorkPlanRepository,
    auth: AuthRepository,
) : ViewModel() {

    /** Made with the id it shows: from its own destination, or from the pane it sits in beside the list. */
    @AssistedFactory
    interface Factory {
        fun create(id: String): WorkPlanDetailViewModel
    }

    private val _state = MutableStateFlow(PlanDetailState())
    val state: StateFlow<PlanDetailState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            auth.sessionState.collect { s -> _state.update { it.copy(meId = (s as? SessionState.SignedIn)?.manager?.id) } }
        }
        load()
    }

    /** Kept here: the screen's composition is dropped while the form is open. */
    private var resumedBefore = false

    fun resumed() {
        if (resumedBefore) load() else resumedBefore = true
    }

    /** Sends the manager's own draft to their boss. */
    fun submitOwn() {
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            when (val r = repository.moveOwn(id, WorkPlanStatus.SUBMITTED, null)) {
                is DataResult.Success -> {
                    _state.update { it.copy(busy = false, message = strings(R.string.mgv_53)) }
                    load()
                }
                is DataResult.Failure -> _state.update { it.copy(busy = false, message = r.error.toMessage(strings)) }
            }
        }
    }

    /** Both need words: why it is off, or what came of it. */
    fun askOwn(complete: Boolean) {
        val d = _state.value.detail ?: return
        _state.update {
            it.copy(
                pending = PendingDecision(
                    if (complete) OWN_COMPLETE else OWN_CANCEL, false, d.plan.content,
                    heading = if (complete) strings(R.string.mg_340) else strings(R.string.mg_341),
                    reasonLabel = if (complete) strings(R.string.mgv_54) else strings(R.string.mgv_55),
                ),
                cancelling = false,
            )
        }
    }

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            when (val r = repository.detail(id)) {
                is DataResult.Success -> _state.update { it.copy(loading = false, detail = r.data) }
                is DataResult.Failure -> _state.update { it.copy(loading = false, error = r.error.toMessage(strings)) }
            }
        }
    }

    fun ask(approve: Boolean) {
        val d = _state.value.detail ?: return
        _state.update { it.copy(pending = PendingDecision(id, approve, d.plan.content), cancelling = false) }
    }

    /** Calling off reads as a refusal: the dialog demands a reason before it confirms. */
    fun askCancel() {
        val d = _state.value.detail ?: return
        _state.update {
            it.copy(
                pending = PendingDecision(
                    CANCEL, false, d.plan.content,
                    heading = strings(R.string.mgv_56), reasonLabel = strings(R.string.mgv_55),
                ),
                cancelling = true,
            )
        }
    }

    fun dismiss() = _state.update { it.copy(pending = null, cancelling = false) }

    fun confirm(note: String, @Suppress("UNUSED_PARAMETER") qty: Int?) {
        val s = _state.value
        val pending = s.pending ?: return
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            val result = when {
                pending.id == OWN_COMPLETE -> repository.moveOwn(id, WorkPlanStatus.COMPLETED, note)
                pending.id == OWN_CANCEL -> repository.moveOwn(id, WorkPlanStatus.CANCELLED, note)
                s.cancelling -> repository.cancel(id, note)
                else -> repository.decide(id, pending.approve, note)
            }
            when (result) {
                is DataResult.Success -> {
                    _state.update {
                        it.copy(
                            busy = false, pending = null, cancelling = false,
                            message = when {
                                pending.id == OWN_COMPLETE -> strings(R.string.mgv_57)
                                pending.id == OWN_CANCEL -> strings(R.string.mgv_58)
                                s.cancelling -> strings(R.string.mgv_59)
                                pending.approve -> strings(R.string.status_approved)
                                else -> strings(R.string.mgv_1)
                            },
                        )
                    }
                    load()
                }
                is DataResult.Failure -> _state.update { it.copy(busy = false, message = result.error.toMessage(strings)) }
            }
        }
    }

    fun messageShown() = _state.update { it.copy(message = null) }
}

@Composable
fun WorkPlanDetailScreen(
    planId: String,
    onBack: () -> Unit,
    onEdit: (String) -> Unit = {},
    viewModel: WorkPlanDetailViewModel =
        hiltViewModel<WorkPlanDetailViewModel, WorkPlanDetailViewModel.Factory>(key = planId) {
            it.create(planId)
        },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // Back from the form, show what was changed.
    LifecycleResumeEffect(Unit) {
        viewModel.resumed()
        onPauseOrDispose { }
    }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            viewModel.messageShown()
        }
    }

    val plan = state.detail?.plan
    // The manager's own plan is ruled on by their boss, not here.
    val mine = plan != null && plan.salesperson?.id == state.meId
    val canDecide = !mine && plan?.status == WorkPlanStatus.SUBMITTED
    val canCancel = !mine && plan != null && plan.assignedByMe &&
        plan.status in setOf(WorkPlanStatus.APPROVED, WorkPlanStatus.SUBMITTED) && !canDecide
    val ownMoves = mine && plan?.status in setOf(WorkPlanStatus.DRAFT, WorkPlanStatus.SUBMITTED, WorkPlanStatus.APPROVED)

    SubScreen(
        title = stringResource(R.string.mg_348),
        subtitle = plan?.salesperson?.name,
        onBack = onBack,
        snackbar = snackbar,
        bottomBar = {
            if (ownMoves) {
                Surface(tonalElevation = 3.dp) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        OutlinedButton(
                            onClick = { viewModel.askOwn(complete = false) },
                            enabled = !state.busy,
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        ) { Text(stringResource(R.string.mg_341)) }
                        when (plan?.status) {
                            WorkPlanStatus.DRAFT -> Button(onClick = viewModel::submitOwn, enabled = !state.busy, modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.mg_305))
                            }
                            WorkPlanStatus.APPROVED -> Button(onClick = {
                                viewModel.askOwn(complete = true)
                            }, enabled = !state.busy, modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.mg_340))
                            }
                            else -> Unit
                        }
                    }
                }
            } else if (canDecide || canCancel) {
                Surface(tonalElevation = 3.dp) {
                    val mod = Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)
                    if (canDecide) {
                        DecisionButtons(onApprove = { viewModel.ask(true) }, onReject = { viewModel.ask(false) }, modifier = mod)
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = mod) {
                            OutlinedButton(
                                onClick = viewModel::askCancel,
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            ) { Text(stringResource(R.string.mg_349)) }
                            // Still to be done: change it rather than cancel and hand it down again.
                            if (plan?.status == WorkPlanStatus.APPROVED) {
                                Button(onClick = { onEdit(plan.id) }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.mg_350)) }
                            }
                        }
                    }
                }
            }
        },
    ) { padding ->
        val detail = state.detail
        when {
            state.loading && detail == null -> LoadingBox(Modifier.padding(padding))
            detail == null -> ErrorBox(state.error ?: stringResource(R.string.mg_351), onRetry = viewModel::load, modifier = Modifier.padding(padding))
            else -> DetailBody(detail, padding)
        }
    }

    state.pending?.let {
        DecisionDialog(pending = it, busy = state.busy, onConfirm = viewModel::confirm, onDismiss = viewModel::dismiss)
    }
}

@Composable
private fun DetailBody(detail: WorkPlanDetail, padding: PaddingValues) {
    val p = detail.plan
    LazyColumn(
        modifier = Modifier.padding(padding).fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(p.content, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                        PlanStatusBadge(p.status)
                    }
                    LabeledLine(stringResource(R.string.lbl_staff), p.salesperson?.let { "${it.name} (${it.code})" })
                    LabeledLine(stringResource(R.string.mg_352), p.categoryName)
                    LabeledLine(stringResource(R.string.lbl_period), formatWindow(p.fromAt, p.toAt))
                    LabeledLine(stringResource(R.string.mg_310), p.place)
                    LabeledLine(stringResource(R.string.mg_89), detail.note)
                    LabeledLine(
                        stringResource(R.string.mg_334),
                        if (p.isAssigned) stringResource(R.string.mgt_88, p.author?.name ?: stringResource(R.string.mg_335)) else stringResource(R.string.plan_self_made),
                    )
                    LabeledLine(stringResource(R.string.mg_76), p.result)
                    LabeledLine(stringResource(R.string.lbl_reason), p.reason)
                }
            }
        }

        if (detail.objects.isNotEmpty()) {
            item { Section("${p.objectKind?.label() ?: stringResource(R.string.mg_194)} (${detail.objects.size})") }
            items(detail.objects, key = { it.targetId }) { o ->
                Column {
                    Text(listOfNotNull(o.code, o.name).joinToString(" – "), style = MaterialTheme.typography.bodyLarge)
                    o.address?.let {
                        Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        if (detail.photos.isNotEmpty()) {
            item {
                Section(stringResource(R.string.cust_photos, detail.photos.size))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(detail.photos) { photo ->
                        AsyncImage(
                            model = photo.url,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.width(160.dp).height(120.dp).clip(RoundedCornerShape(8.dp)),
                        )
                    }
                }
            }
        }

        if (detail.history.isNotEmpty()) {
            item { Section(stringResource(R.string.mg_353)) }
            items(detail.history) { h ->
                Column {
                    Text(
                        "${formatDateTime(h.at)} · ${h.status.label()}",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(
                        listOfNotNull(h.actor, h.reason).joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun Section(text: String) {
    Text(text, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 4.dp))
}
