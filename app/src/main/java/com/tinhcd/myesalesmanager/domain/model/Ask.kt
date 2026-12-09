package com.tinhcd.myesalesmanager.domain.model

import java.time.LocalDate

/** Hỏi nhanh: a model's answer to a manager's question about their team. */
data class AskAnswer(
    val text: String,
    /** The figures the answer was drawn from, for the manager to check it against. */
    val sources: List<AskSource>,
)

/** One set of figures an answer was drawn from: a day's, a month's (its first day), or today's. */
data class AskSource(val kind: Kind, val date: LocalDate?) {
    enum class Kind { OVERVIEW, VISITS, SALES, APPROVALS, OTHER }
}
