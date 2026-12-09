package com.tinhcd.myesalesmanager.feature.ask

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tinhcd.myesalesmanager.R
import com.tinhcd.myesalesmanager.core.ui.AppStrings
import com.tinhcd.myesalesmanager.domain.AppError
import com.tinhcd.myesalesmanager.domain.DataResult
import com.tinhcd.myesalesmanager.domain.model.AskSource
import com.tinhcd.myesalesmanager.domain.repository.AskRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The server takes questions up to this long. */
const val MAX_QUESTION = 300

/** One question and, once it is in, its answer or why there is none. */
data class AskExchange(
    val id: Int,
    val question: String,
    val answer: String? = null,
    val sources: List<AskSource> = emptyList(),
    val error: String? = null,
) {
    val pending: Boolean get() = answer == null && error == null
}

data class AskState(
    val input: String = "",
    val exchanges: List<AskExchange> = emptyList(),
) {
    /** One question at a time: each costs one of the day's thirty. */
    val busy: Boolean get() = exchanges.any { it.pending }
    val canSend: Boolean get() = !busy && input.isNotBlank()
}

@HiltViewModel
class AskViewModel @Inject constructor(
    private val strings: AppStrings,
    private val repository: AskRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(AskState())
    val state: StateFlow<AskState> = _state.asStateFlow()

    private var nextId = 0

    fun edit(text: String) = _state.update { it.copy(input = text.take(MAX_QUESTION)) }

    /** Sends what was typed, and clears the field for the next question. */
    fun send() {
        val s = _state.value
        if (!s.canSend) return
        _state.update { it.copy(input = "") }
        ask(s.input.trim())
    }

    /** Asks [question] as it stands: a suggestion, or what [send] took from the field. */
    fun ask(question: String) {
        if (_state.value.busy || question.isBlank()) return
        val exchange = AskExchange(id = nextId++, question = question)
        _state.update { it.copy(exchanges = it.exchanges + exchange) }
        answer(exchange.id, question)
    }

    /** Asks a question that got no answer once more, in the same place. */
    fun retry(id: Int) {
        val failed = _state.value.exchanges.find { it.id == id && it.error != null } ?: return
        if (_state.value.busy) return
        replace(id) { it.copy(error = null) }
        answer(id, failed.question)
    }

    private fun answer(id: Int, question: String) {
        viewModelScope.launch {
            when (val r = repository.ask(question)) {
                is DataResult.Success -> replace(id) { it.copy(answer = r.data.text, sources = r.data.sources) }
                is DataResult.Failure -> replace(id) { it.copy(error = r.error.askMessage()) }
            }
        }
    }

    private fun replace(id: Int, change: (AskExchange) -> AskExchange) =
        _state.update { s -> s.copy(exchanges = s.exchanges.map { if (it.id == id) change(it) else it }) }

    private fun AppError.askMessage(): String = strings(
        when {
            this is AppError.Network -> R.string.error_network
            this is AppError.Auth -> R.string.error_session_expired
            this !is AppError.Server -> R.string.ask_err_other
            code == HTTP_OFF -> R.string.ask_err_off
            code == HTTP_LIMIT -> R.string.ask_err_limit
            code == HTTP_FORBIDDEN -> R.string.ask_err_forbidden
            code == HTTP_BAD_GATEWAY || code == HTTP_TIMEOUT -> R.string.ask_err_busy
            else -> R.string.ask_err_other
        },
    )

    private companion object {
        const val HTTP_FORBIDDEN = 403
        const val HTTP_LIMIT = 429
        const val HTTP_BAD_GATEWAY = 502
        const val HTTP_OFF = 503
        const val HTTP_TIMEOUT = 504
    }
}
