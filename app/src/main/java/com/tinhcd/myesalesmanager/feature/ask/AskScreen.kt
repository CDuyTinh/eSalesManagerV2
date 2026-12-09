package com.tinhcd.myesalesmanager.feature.ask

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tinhcd.myesalesmanager.R
import com.tinhcd.myesalesmanager.core.ui.SubScreen
import com.tinhcd.myesalesmanager.core.ui.formatDay
import com.tinhcd.myesalesmanager.core.ui.theme.MyeSalesTheme
import com.tinhcd.myesalesmanager.domain.model.AskSource
import com.tinhcd.myesalesmanager.feature.common.PreviewSamples
import java.time.format.DateTimeFormatter

private val monthFormat = DateTimeFormatter.ofPattern("MM/yyyy")

/** The questions offered before the first one is typed. */
private val SUGGESTIONS = listOf(
    R.string.ask_suggest_sales,
    R.string.ask_suggest_visits,
    R.string.ask_suggest_approvals,
    R.string.ask_suggest_customers,
)

/** Hỏi nhanh: questions about the team in plain words, answered from its figures. */
@Composable
fun AskScreen(onBack: () -> Unit, modifier: Modifier = Modifier, viewModel: AskViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    SubScreen(title = stringResource(R.string.ask_title), onBack = onBack) { padding ->
        AskContent(
            state = state,
            onEdit = viewModel::edit,
            onSend = viewModel::send,
            onAsk = viewModel::ask,
            onRetry = viewModel::retry,
            modifier = modifier.padding(padding),
        )
    }
}

@Composable
internal fun AskContent(
    state: AskState,
    onEdit: (String) -> Unit,
    onSend: () -> Unit,
    onAsk: (String) -> Unit,
    onRetry: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val list = rememberLazyListState()
    // The newest question, then its answer, scrolled into view as each arrives.
    val last = state.exchanges.lastOrNull()
    LaunchedEffect(state.exchanges.size, last?.pending) {
        if (last != null) list.animateScrollToItem(state.exchanges.size)
    }

    Column(modifier.fillMaxSize().imePadding()) {
        LazyColumn(
            state = list,
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(key = "intro") { Intro(enabled = !state.busy, onAsk = onAsk) }
            items(state.exchanges, key = { it.id }) { Exchange(it, onRetry = { onRetry(it.id) }) }
        }
        HorizontalDivider()
        QuestionField(state.input, canSend = state.canSend, onEdit = onEdit, onSend = onSend)
    }
}

@Composable
private fun Intro(enabled: Boolean, onAsk: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(stringResource(R.string.ask_intro), style = MaterialTheme.typography.bodyLarge)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SUGGESTIONS.forEach { id ->
                val question = stringResource(id)
                SuggestionChip(onClick = { onAsk(question) }, label = { Text(question) }, enabled = enabled)
            }
        }
        Text(
            stringResource(R.string.ask_caution),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun Exchange(exchange: AskExchange, onRetry: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp),
                modifier = Modifier.padding(start = 48.dp),
            ) {
                Text(
                    exchange.question,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
        }
        // Read out by TalkBack as it arrives: the answer takes a few seconds.
        Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
            when {
                exchange.answer != null -> Answer(exchange.answer, exchange.sources)
                exchange.error != null -> Column {
                    Text(exchange.error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = onRetry) { Text(stringResource(R.string.ask_retry)) }
                }
                else -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text(
                        stringResource(R.string.ask_thinking),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun Answer(text: String, sources: List<AskSource>) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(text, style = MaterialTheme.typography.bodyLarge)
        val named = sources.mapNotNull { sourceLabel(it) }
        if (named.isNotEmpty()) {
            Text(
                stringResource(R.string.ask_sources, named.joinToString(" · ")),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Names a set of figures as the app's own screens do, so the manager can look them up. */
@Composable
private fun sourceLabel(source: AskSource): String? {
    val date = source.date
    return when (source.kind) {
        AskSource.Kind.OVERVIEW -> date?.let { stringResource(R.string.ask_source_overview, formatDay(it)) }
        AskSource.Kind.VISITS -> date?.let { stringResource(R.string.ask_source_visits, formatDay(it)) }
        AskSource.Kind.SALES -> date?.let { stringResource(R.string.ask_source_sales, it.format(monthFormat)) }
        AskSource.Kind.APPROVALS -> stringResource(R.string.ask_source_approvals)
        AskSource.Kind.OTHER -> null
    }
}

@Composable
private fun QuestionField(text: String, canSend: Boolean, onEdit: (String) -> Unit, onSend: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
    ) {
        OutlinedTextField(
            value = text,
            onValueChange = onEdit,
            placeholder = { Text(stringResource(R.string.ask_placeholder)) },
            maxLines = 4,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { onSend() }),
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onSend, enabled = canSend) {
            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = stringResource(R.string.ask_send))
        }
    }
}

@Preview
@Composable
private fun AskEmptyPreview() {
    MyeSalesTheme {
        Surface {
            AskContent(AskState(), onEdit = {}, onSend = {}, onAsk = {}, onRetry = {})
        }
    }
}

@Preview
@Composable
private fun AskAnsweredPreview() {
    val day = PreviewSamples.day
    MyeSalesTheme {
        Surface {
            AskContent(
                state = AskState(
                    input = "Còn NVBH nào chưa chấm công?",
                    exchanges = listOf(
                        AskExchange(
                            id = 0,
                            question = "Doanh số nhóm hôm nay thế nào?",
                            answer = "Hôm nay nhóm bán 48,6 triệu đ từ 23 đơn, đạt 9/14 lượt viếng thăm.\n" +
                                "• Dẫn đầu: Trần Thị Bình, 15,2 triệu đ\n" +
                                "• Chưa có đơn: Lê Văn Cường",
                            sources = listOf(AskSource(AskSource.Kind.OVERVIEW, day)),
                        ),
                        AskExchange(id = 1, question = "Top 3 khách hàng tháng này?", error = "Chưa trả lời được câu này. Thử lại sau."),
                    ),
                ),
                onEdit = {},
                onSend = {},
                onAsk = {},
                onRetry = {},
            )
        }
    }
}
