package com.tinhcd.myesalesmanager.navigation

import com.tinhcd.myesalesmanager.domain.model.ReportKind
import com.tinhcd.myesalesmanager.domain.model.TradeKind
import com.tinhcd.myesalesmanager.domain.model.WorkPlanStatus
import com.tinhcd.myesalesmanager.feature.workwith.QtyMode
import kotlinx.serialization.Serializable

/**
 * Every destination in the app, as a type.
 *
 * A destination's arguments are its properties, so a screen cannot be opened
 * without the ones it needs or with one of the wrong type, and its ViewModel
 * reads them back with `toRoute()` rather than by a name kept in a constant.
 * The graph used to be strings, matched in the order they were declared:
 * "plans/assign" had to come before "plans/{planId}", or "assign" was read as
 * a plan's id. Types have no such order.
 *
 * Kinds and modes travel as their wire codes, not as enums: Navigation finds an
 * enum argument's class by its name, which R8 renames in a release build. The
 * typed constructors keep callers from writing a code by hand.
 */
sealed interface Destination {

    @Serializable
    data object Login : Destination

    @Serializable
    data object Shell : Destination

    @Serializable
    data object Ask : Destination

    // --- approvals ---------------------------------------------------------------

    @Serializable
    data object LeaveApprovals : Destination

    @Serializable
    data object LeaveCalendar : Destination

    @Serializable
    data object CustomerApprovals : Destination

    @Serializable
    data class CustomerApproval(val customerId: String) : Destination

    @Serializable
    data class TradeApprovals(val kind: String) : Destination {
        constructor(kind: TradeKind) : this(kind.code)
    }

    @Serializable
    data object DisplayResultApprovals : Destination

    // --- work plans --------------------------------------------------------------

    /** The team's plans, or with [mine] the manager's own; [status] narrows the opening filter. */
    @Serializable
    data class Plans(val status: String? = null, val mine: Boolean = false) : Destination {
        constructor(status: WorkPlanStatus) : this(status.code)
    }

    @Serializable
    data class PlanDetail(val planId: String) : Destination

    /** A new plan for a rep, or with [self] the manager's own; [editId] reopens one to change. */
    @Serializable
    data class AssignPlan(val self: Boolean = false, val editId: String? = null) : Destination

    // --- reports -----------------------------------------------------------------

    @Serializable
    data class Report(val kind: String) : Destination {
        constructor(kind: ReportKind) : this(kind.code)
    }

    /** Its own screen rather than a report kind: a map, not a list. */
    @Serializable
    data object MapReport : Destination

    // --- working alongside a rep -------------------------------------------------

    @Serializable
    data object WorkWith : Destination

    @Serializable
    data class WorkWithVisit(val visitId: String) : Destination

    /** Counting the shelf or taking an order for the rep: the same screen, two modes. */
    @Serializable
    data class WorkWithQty(val visitId: String, val mode: String) : Destination {
        constructor(visitId: String, mode: QtyMode) : this(visitId, mode.code)
    }

    @Serializable
    data class WorkWithPosm(val visitId: String) : Destination

    @Serializable
    data class WorkWithMarket(val visitId: String) : Destination

    @Serializable
    data class WorkWithSurvey(val visitId: String, val surveyId: String) : Destination

    @Serializable
    data class WorkWithFeedback(val visitId: String) : Destination

    // --- routes ------------------------------------------------------------------

    @Serializable
    data object RouteList : Destination

    @Serializable
    data class RouteDetail(val routeId: String) : Destination

    // --- coaching (EDAC) ---------------------------------------------------------

    @Serializable
    data object Edac : Destination

    @Serializable
    data object EdacCriteria : Destination

    @Serializable
    data class EdacTraining(val trainingId: String) : Destination

    /** One step of a coaching session, by its index; [customerId] once it is about one outlet. */
    @Serializable
    data class EdacTrainingStep(val trainingId: String, val step: Int, val customerId: String? = null) : Destination

    @Serializable
    data class EdacFinish(val trainingId: String) : Destination

    @Serializable
    data class EdacResult(val trainingId: String) : Destination

    // --- preparing the team ------------------------------------------------------

    @Serializable
    data object Stock : Destination

    @Serializable
    data object Targets : Destination

    @Serializable
    data object SalesFocus : Destination

    @Serializable
    data object TeamCustomers : Destination

    @Serializable
    data class EditCustomer(val customerId: String) : Destination

    // --- the manager's own -------------------------------------------------------

    @Serializable
    data object WorkDay : Destination

    @Serializable
    data object MyLeave : Destination

    @Serializable
    data object WorkNotes : Destination

    @Serializable
    data object Notifications : Destination

    @Serializable
    data object Password : Destination

    @Serializable
    data object Settings : Destination
}
