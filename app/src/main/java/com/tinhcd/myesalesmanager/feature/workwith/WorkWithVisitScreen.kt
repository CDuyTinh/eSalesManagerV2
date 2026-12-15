package com.tinhcd.myesalesmanager.feature.workwith

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import coil3.compose.AsyncImage
import com.tinhcd.myesalesmanager.R
import com.tinhcd.myesalesmanager.core.location.LocationProvider
import com.tinhcd.myesalesmanager.core.permission.rememberPermissionRequest
import com.tinhcd.myesalesmanager.core.photo.PhotoStore
import com.tinhcd.myesalesmanager.core.photo.PhotoTarget
import com.tinhcd.myesalesmanager.core.ui.AppStrings
import com.tinhcd.myesalesmanager.core.ui.ErrorBox
import com.tinhcd.myesalesmanager.core.ui.Kpi
import com.tinhcd.myesalesmanager.core.ui.LoadingBox
import com.tinhcd.myesalesmanager.core.ui.StatusPill
import com.tinhcd.myesalesmanager.core.ui.SubScreen
import com.tinhcd.myesalesmanager.core.ui.formatDateTime
import com.tinhcd.myesalesmanager.core.ui.formatDong
import com.tinhcd.myesalesmanager.domain.DataResult
import com.tinhcd.myesalesmanager.domain.model.DisplayScore
import com.tinhcd.myesalesmanager.domain.model.DisplayToScore
import com.tinhcd.myesalesmanager.domain.model.VisitTasks
import com.tinhcd.myesalesmanager.domain.model.WorkWithVisit
import com.tinhcd.myesalesmanager.domain.repository.WorkWithRepository
import com.tinhcd.myesalesmanager.feature.approval.LabeledLine
import com.tinhcd.myesalesmanager.feature.approval.toMessage
import com.tinhcd.myesalesmanager.feature.common.label
import com.tinhcd.myesalesmanager.feature.common.title
import com.tinhcd.myesalesmanager.navigation.Destination
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

/** The score being filled in for one programme. */
data class ScoreDraft(
    val program: DisplayToScore,
    val faces: String = "",
    val achieved: Boolean = false,
    val note: String = "",
    val photos: List<String> = emptyList(),
)

data class WorkWithVisitState(
    val loading: Boolean = true,
    val error: String? = null,
    val visit: WorkWithVisit? = null,
    val draft: ScoreDraft? = null,
    val saving: Boolean = false,
    val checkingOut: Boolean = false,
    val askCheckOut: Boolean = false,
    val message: String? = null,
    val closed: Boolean = false,
)

@HiltViewModel
class WorkWithVisitViewModel @Inject constructor(
    private val strings: AppStrings,
    savedState: SavedStateHandle,
    private val repository: WorkWithRepository,
    private val photos: PhotoStore,
    private val location: LocationProvider,
) : ViewModel() {

    private val visitId: String = savedState.toRoute<Destination.WorkWithVisit>().visitId

    private val _state = MutableStateFlow(WorkWithVisitState())
    val state: StateFlow<WorkWithVisitState> = _state.asStateFlow()

    /** The file the camera is writing into, until it reports back. */
    private var pendingShot: PhotoTarget? = null

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            when (val r = repository.visit(visitId)) {
                is DataResult.Success -> _state.update { it.copy(loading = false, visit = r.data) }
                is DataResult.Failure -> _state.update { it.copy(loading = false, error = r.error.toMessage(strings)) }
            }
        }
    }

    /**
     * Kept here, not in the screen: navigation drops the screen's composition
     * while a step is open, so a flag remembered there is false again on return
     * and the reload never happened. The first resume follows [init]'s load.
     */
    private var resumedBefore = false

    fun resumed() {
        if (resumedBefore) load() else resumedBefore = true
    }

    fun openScore(p: DisplayToScore) = _state.update {
        it.copy(draft = ScoreDraft(p, faces = p.myFaces?.toString().orEmpty(), achieved = p.myAchieved ?: false))
    }

    fun closeScore() {
        _state.value.draft?.photos?.forEach(photos::delete)
        _state.update { it.copy(draft = null) }
    }

    /**
     * Typing a count suggests the verdict from the level's requirement, but the
     * switch stays the supervisor's — the legacy kept Evaluate separate from
     * FaceRemark for the same reason: a full shelf can still be the wrong shelf.
     */
    fun setFaces(v: String) = _state.update { s ->
        val d = s.draft ?: return@update s
        val digits = v.filter(Char::isDigit).take(4)
        val count = digits.toIntOrNull()
        s.copy(draft = d.copy(faces = digits, achieved = count?.let { it >= d.program.requiredFaces } ?: d.achieved))
    }

    fun setAchieved(v: Boolean) = _state.update { s -> s.copy(draft = s.draft?.copy(achieved = v)) }
    fun setNote(v: String) = _state.update { s -> s.copy(draft = s.draft?.copy(note = v)) }

    fun newShot(): PhotoTarget = photos.newTarget().also { pendingShot = it }

    fun onShot(saved: Boolean) {
        val shot = pendingShot ?: return
        pendingShot = null
        if (!saved) {
            photos.delete(shot.path)
            return
        }
        _state.update { s -> s.copy(draft = s.draft?.let { it.copy(photos = it.photos + shot.path) }) }
    }

    fun removePhoto(path: String) {
        photos.delete(path)
        _state.update { s -> s.copy(draft = s.draft?.let { it.copy(photos = it.photos - path) }) }
    }

    fun saveScore() {
        val d = _state.value.draft ?: return
        val faces = d.faces.toIntOrNull()
        if (faces == null) {
            _state.update { it.copy(message = strings(R.string.mgv_75)) }
            return
        }
        if (d.photos.isEmpty()) {
            _state.update { it.copy(message = strings(R.string.mgv_76)) }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(saving = true) }
            val score =
                DisplayScore(visitId, d.program.programId, d.program.levelId, faces, d.achieved, d.note, d.photos)
            when (val r = repository.scoreDisplay(score)) {
                is DataResult.Success -> {
                    _state.update { it.copy(saving = false, draft = null, message = strings(R.string.mgv_77, d.program.programCode)) }
                    load()
                }
                is DataResult.Failure -> _state.update { it.copy(saving = false, message = r.error.toMessage(strings)) }
            }
        }
    }

    fun askCheckOut(v: Boolean) = _state.update { it.copy(askCheckOut = v) }

    fun checkOut(note: String) {
        viewModelScope.launch {
            _state.update { it.copy(checkingOut = true) }
            val here = runCatching { location.currentLocation() }.getOrNull()
            when (val r = repository.checkOut(visitId, note, here)) {
                is DataResult.Success -> _state.update { it.copy(checkingOut = false, askCheckOut = false, closed = true) }
                is DataResult.Failure -> _state.update { it.copy(checkingOut = false, message = r.error.toMessage(strings)) }
            }
        }
    }

    fun messageShown() = _state.update { it.copy(message = null) }
}

@Composable
fun WorkWithVisitScreen(
    onBack: () -> Unit,
    onOpenStep: (InStoreStep, String) -> Unit = { _, _ -> },
    viewModel: WorkWithVisitViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    // Back from a step, the summary of what the call has done must be current.
    LifecycleResumeEffect(Unit) {
        viewModel.resumed()
        onPauseOrDispose { }
    }

    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { viewModel.onShot(it) }
    // Asked on entry, as before, and again from the shutter: refused, it explains
    // why rather than opening a camera that cannot start.
    val cameraPermission = rememberPermissionRequest(
        listOf(Manifest.permission.CAMERA),
        stringResource(R.string.permission_rationale_camera),
    )
    LaunchedEffect(Unit) { cameraPermission.launch() }

    LaunchedEffect(state.closed) { if (state.closed) onBack() }
    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            viewModel.messageShown()
        }
    }

    val visit = state.visit
    SubScreen(
        title = visit?.customerName ?: stringResource(R.string.mg_29),
        subtitle = visit?.let { stringResource(R.string.mgt_110, it.rep?.name.orEmpty()) },
        onBack = onBack,
        snackbar = snackbar,
        bottomBar = {
            if (visit?.isOpen == true) {
                Surface(tonalElevation = 3.dp) {
                    Button(
                        onClick = { viewModel.askCheckOut(true) },
                        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp, 8.dp).height(48.dp),
                    ) { Text("Check-out") }
                }
            }
        },
    ) { padding ->
        when {
            state.loading && visit == null -> LoadingBox(Modifier.padding(padding))
            visit == null -> ErrorBox(state.error ?: stringResource(R.string.mg_392), onRetry = viewModel::load, modifier = Modifier.padding(padding))
            else -> LazyColumn(
                modifier = Modifier.padding(padding).fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item { VisitInfo(visit) }
                visit.tasks?.let { tasks ->
                    item { InStoreSteps(tasks, open = visit.isOpen) { step -> onOpenStep(step, visit.visitId) } }
                }
                item {
                    Text(stringResource(R.string.mgt_111, visit.programs.size), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                }
                if (visit.programs.isEmpty()) {
                    item { Text(stringResource(R.string.mg_393), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                items(visit.programs, key = { it.programId }) { p ->
                    ProgramCard(p, canScore = visit.isOpen) { viewModel.openScore(p) }
                }
            }
        }
    }

    state.draft?.let { draft ->
        ScoreDialog(
            draft = draft,
            saving = state.saving,
            onFaces = viewModel::setFaces,
            onAchieved = viewModel::setAchieved,
            onNote = viewModel::setNote,
            onShoot = { cameraPermission.launch { takePicture.launch(viewModel.newShot().uri) } },
            onRemove = viewModel::removePhoto,
            onSave = viewModel::saveScore,
            onDismiss = viewModel::closeScore,
        )
    }

    if (state.askCheckOut) {
        var note by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { if (!state.checkingOut) viewModel.askCheckOut(false) },
            title = { Text("Check-out") },
            text = {
                OutlinedTextField(
                    value = note, onValueChange = { note = it },
                    label = { Text(stringResource(R.string.mg_394)) }, minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = { viewModel.checkOut(note) }, enabled = !state.checkingOut) {
                    Text(if (state.checkingOut) stringResource(R.string.action_saving) else "Check-out")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    viewModel.askCheckOut(false)
                }, enabled = !state.checkingOut) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

@Composable
private fun VisitInfo(v: WorkWithVisit) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${v.customerCode} – ${v.customerName}", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                StatusPill(
                    if (v.isOpen) stringResource(R.string.mg_239) else stringResource(R.string.mg_395),
                    if (v.isOpen) Kpi.ink(Kpi.Orange) else Kpi.ink(Kpi.Green),
                )
            }
            LabeledLine(stringResource(R.string.lbl_address), v.customerAddress)
            LabeledLine(stringResource(R.string.lbl_phone), v.customerPhone)
            LabeledLine(
                "Check-in",
                v.checkInAt?.let {
                    formatDateTime(it) + (v.distanceM?.let { d -> stringResource(R.string.mgt_112, d) } ?: "")
                },
            )
            LabeledLine("Check-out", v.checkOutAt?.let(::formatDateTime))
            LabeledLine(
                stringResource(R.string.mg_396),
                listOfNotNull(
                    v.repStatus?.label() ?: stringResource(R.string.mg_387),
                    v.repCheckIn?.let { stringResource(R.string.mgt_43, formatDateTime(it).takeLast(5)) },
                    if (v.repOrderAmount > 0) stringResource(R.string.mgt_113, formatDong(v.repOrderAmount)) else null,
                ).joinToString(" · "),
            )
            LabeledLine(stringResource(R.string.mg_397), v.note)
        }
    }
}

@Composable
private fun ProgramCard(p: DisplayToScore, canScore: Boolean, onScore: () -> Unit) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("${p.programCode} – ${p.programName}", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.mgt_114, p.levelName, p.requiredFaces), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ScorePill("NV", p.repFaces, p.repAchieved)
                ScorePill(stringResource(R.string.mg_398), p.myFaces, p.myAchieved)
            }
            if (canScore) {
                OutlinedButton(onClick = onScore, modifier = Modifier.fillMaxWidth()) {
                    Text(if (p.myAuditId == null) stringResource(R.string.mg_399) else stringResource(R.string.mg_400))
                }
            }
        }
    }
}

@Composable
private fun ScorePill(who: String, faces: Int?, achieved: Boolean?) {
    val text = if (faces == null) stringResource(R.string.mgt_115, who) else stringResource(R.string.mgt_116, who, faces, if (achieved == true) stringResource(R.string.mg_401) else stringResource(R.string.mg_402))
    val color = when (achieved) {
        true -> Kpi.ink(Kpi.Green)
        false -> Kpi.ink(Kpi.Orange)
        null -> Kpi.ink(Kpi.Slate)
    }
    StatusPill(text, color)
}

@Composable
private fun ScoreDialog(
    draft: ScoreDraft,
    saving: Boolean,
    onFaces: (String) -> Unit,
    onAchieved: (Boolean) -> Unit,
    onNote: (String) -> Unit,
    onShoot: () -> Unit,
    onRemove: (String) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(stringResource(R.string.mgt_117, draft.program.programCode)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.mgt_114, draft.program.levelName, draft.program.requiredFaces), style = MaterialTheme.typography.bodyLarge)
                OutlinedTextField(
                    value = draft.faces, onValueChange = onFaces,
                    label = { Text(stringResource(R.string.mg_403)) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.mg_404), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Switch(checked = draft.achieved, onCheckedChange = onAchieved)
                }
                OutlinedTextField(
                    value = draft.note, onValueChange = onNote,
                    label = { Text(stringResource(R.string.mg_89)) }, modifier = Modifier.fillMaxWidth(),
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(draft.photos) { path ->
                        AsyncImage(
                            model = File(path),
                            contentDescription = stringResource(R.string.mg_405),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(72.dp).clip(RoundedCornerShape(8.dp)),
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onShoot, enabled = !saving) { Text(stringResource(R.string.mgt_98, draft.photos.size)) }
                    if (draft.photos.isNotEmpty()) {
                        TextButton(onClick = { onRemove(draft.photos.last()) }, enabled = !saving) { Text(stringResource(R.string.mg_406)) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onSave, enabled = !saving) {
                Text(if (saving) stringResource(R.string.action_saving) else stringResource(R.string.mg_57))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !saving) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/** The legacy in-call steps a supervisor can do alongside the rep. */
enum class InStoreStep(val viTitle: String) {
    STOCK("Kiểm tồn"),
    ORDER("Đặt hàng hộ"),
    POSM("Kiểm POSM"),
    MARKET("Thông tin thị trường"),
    FEEDBACK("Phản hồi khách hàng"),
}

@Composable
private fun InStoreSteps(t: VisitTasks, open: Boolean, onOpen: (InStoreStep) -> Unit) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.mg_408), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            InStoreStep.entries.forEach { step ->
                val done = when (step) {
                    InStoreStep.STOCK -> t.stockCountedAt?.let {
                        stringResource(R.string.mgt_118, t.stockCountLines, formatDateTime(it).takeLast(5))
                    }
                    InStoreStep.ORDER -> t.orders.takeIf {
                        it.isNotEmpty()
                    }?.let { o -> stringResource(R.string.mgt_68, o.size, formatDong(o.sumOf { it.totalAmount })) }
                    InStoreStep.POSM -> t.posmChecked.takeIf { it > 0 }?.let { stringResource(R.string.mgt_119, it) }
                    InStoreStep.MARKET -> t.surveysDone.takeIf { it > 0 }?.let { stringResource(R.string.mgt_120, it) }
                    InStoreStep.FEEDBACK -> if (t.feedback) stringResource(R.string.mg_409) else null
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) {
                        Text(step.title(), style = MaterialTheme.typography.bodyLarge)
                        Text(
                            done ?: stringResource(R.string.mg_410),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (done != null) {
                                Kpi.ink(Kpi.Green)
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                    // A closed call can still be looked at; nothing more is recorded on it.
                    TextButton(onClick = {
                        onOpen(step)
                    }, enabled = open) { Text(if (done != null) stringResource(R.string.mg_411) else stringResource(R.string.mg_412)) }
                }
            }
            if (open && t.minMinutes > 0) {
                Text(stringResource(R.string.mgt_121, t.minMinutes), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
