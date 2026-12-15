package com.tinhcd.myesalesmanager.navigation

import androidx.compose.runtime.Composable
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.tinhcd.myesalesmanager.core.ui.ListDetail
import com.tinhcd.myesalesmanager.domain.model.AppNotification
import com.tinhcd.myesalesmanager.domain.model.EdacStep
import com.tinhcd.myesalesmanager.domain.model.NotificationKind
import com.tinhcd.myesalesmanager.domain.model.ReportKind
import com.tinhcd.myesalesmanager.domain.model.TradeKind
import com.tinhcd.myesalesmanager.domain.model.WorkPlanStatus
import com.tinhcd.myesalesmanager.feature.approval.ApprovalTarget
import com.tinhcd.myesalesmanager.feature.approval.CustomerApprovalDetailScreen
import com.tinhcd.myesalesmanager.feature.approval.CustomerApprovalScreen
import com.tinhcd.myesalesmanager.feature.approval.CustomerApprovalViewModel
import com.tinhcd.myesalesmanager.feature.approval.DisplayResultApprovalScreen
import com.tinhcd.myesalesmanager.feature.approval.LeaveApprovalScreen
import com.tinhcd.myesalesmanager.feature.approval.LeaveCalendarScreen
import com.tinhcd.myesalesmanager.feature.approval.TradeApprovalScreen
import com.tinhcd.myesalesmanager.feature.ask.AskScreen
import com.tinhcd.myesalesmanager.feature.auth.LoginScreen
import com.tinhcd.myesalesmanager.feature.edac.EdacCriteriaScreen
import com.tinhcd.myesalesmanager.feature.edac.EdacFinishScreen
import com.tinhcd.myesalesmanager.feature.edac.EdacHomeScreen
import com.tinhcd.myesalesmanager.feature.edac.EdacResultScreen
import com.tinhcd.myesalesmanager.feature.edac.EdacStepScreen
import com.tinhcd.myesalesmanager.feature.edac.EdacTrainingScreen
import com.tinhcd.myesalesmanager.feature.personal.MyLeaveScreen
import com.tinhcd.myesalesmanager.feature.personal.NotificationsScreen
import com.tinhcd.myesalesmanager.feature.personal.PasswordScreen
import com.tinhcd.myesalesmanager.feature.personal.PersonalTarget
import com.tinhcd.myesalesmanager.feature.personal.WorkDayScreen
import com.tinhcd.myesalesmanager.feature.personal.WorkNotesScreen
import com.tinhcd.myesalesmanager.feature.prepare.EditCustomerScreen
import com.tinhcd.myesalesmanager.feature.prepare.SalesFocusScreen
import com.tinhcd.myesalesmanager.feature.prepare.StockScreen
import com.tinhcd.myesalesmanager.feature.prepare.TeamCustomersScreen
import com.tinhcd.myesalesmanager.feature.report.MapReportScreen
import com.tinhcd.myesalesmanager.feature.report.ReportScreen
import com.tinhcd.myesalesmanager.feature.route.RouteDetailScreen
import com.tinhcd.myesalesmanager.feature.route.RoutesScreen
import com.tinhcd.myesalesmanager.feature.route.RoutesViewModel
import com.tinhcd.myesalesmanager.feature.settings.SettingsScreen
import com.tinhcd.myesalesmanager.feature.shell.MainShell
import com.tinhcd.myesalesmanager.feature.targets.TargetsScreen
import com.tinhcd.myesalesmanager.feature.workplan.AssignWorkPlanScreen
import com.tinhcd.myesalesmanager.feature.workplan.TaskTarget
import com.tinhcd.myesalesmanager.feature.workplan.TeamPlansScreen
import com.tinhcd.myesalesmanager.feature.workplan.TeamPlansViewModel
import com.tinhcd.myesalesmanager.feature.workplan.WorkPlanDetailScreen
import com.tinhcd.myesalesmanager.feature.workwith.CompetitorSurveyScreen
import com.tinhcd.myesalesmanager.feature.workwith.CustomerFeedbackScreen
import com.tinhcd.myesalesmanager.feature.workwith.InStoreStep
import com.tinhcd.myesalesmanager.feature.workwith.MarketInfoScreen
import com.tinhcd.myesalesmanager.feature.workwith.PosmCheckScreen
import com.tinhcd.myesalesmanager.feature.workwith.ProductQtyScreen
import com.tinhcd.myesalesmanager.feature.workwith.QtyMode
import com.tinhcd.myesalesmanager.feature.workwith.WorkWithRouteScreen
import com.tinhcd.myesalesmanager.feature.workwith.WorkWithVisitScreen
import com.tinhcd.myesalesmanager.push.FollowPushRoute

@Composable
fun AppNavHost(startDestination: Destination) {
    val nav = rememberNavController()
    val back: () -> Unit = { nav.popBackStack() }
    FollowPushRoute(nav, Destination.Shell, ::pushDestination)

    NavHost(navController = nav, startDestination = startDestination) {
        composable<Destination.Login> {
            LoginScreen(
                onSignedIn = {
                    nav.navigate(Destination.Shell) { popUpTo<Destination.Login> { inclusive = true } }
                },
            )
        }
        composable<Destination.Shell> {
            MainShell(
                onSignedOut = {
                    nav.navigate(Destination.Login) { popUpTo<Destination.Shell> { inclusive = true } }
                },
                onOpenApproval = { nav.navigate(destinationOf(it)) },
                onOpenTask = { nav.navigate(destinationOf(it)) },
                onOpenReport = {
                    nav.navigate(if (it == ReportKind.MAP) Destination.MapReport else Destination.Report(it))
                },
                onOpenPersonal = { nav.navigate(destinationOf(it)) },
                onOpenAsk = { nav.navigate(Destination.Ask) },
            )
        }

        composable<Destination.Ask> { AskScreen(onBack = back) }
        composable<Destination.Stock> { StockScreen(onBack = back) }
        composable<Destination.Targets> { TargetsScreen(onBack = back) }
        composable<Destination.MapReport> { MapReportScreen(onBack = back) }
        composable<Destination.SalesFocus> { SalesFocusScreen(onBack = back) }
        composable<Destination.TeamCustomers> {
            TeamCustomersScreen(onBack = back, onOpen = { nav.navigate(Destination.EditCustomer(it)) })
        }
        composable<Destination.EditCustomer> { EditCustomerScreen(onBack = back) }

        composable<Destination.WorkDay> { WorkDayScreen(onBack = back) }
        composable<Destination.MyLeave> { MyLeaveScreen(onBack = back) }
        composable<Destination.WorkNotes> { WorkNotesScreen(onBack = back) }
        composable<Destination.Password> { PasswordScreen(onBack = back) }
        composable<Destination.Settings> { SettingsScreen(onBack = back) }
        composable<Destination.Notifications> {
            NotificationsScreen(onBack = back, onOpen = { n -> destinationOf(n)?.let { nav.navigate(it) } })
        }

        composable<Destination.WorkWith> {
            WorkWithRouteScreen(onBack = back, onOpenVisit = { nav.navigate(Destination.WorkWithVisit(it)) })
        }
        composable<Destination.WorkWithVisit> {
            WorkWithVisitScreen(
                onBack = back,
                onOpenStep = { step, visitId -> nav.navigate(inStore(step, visitId)) },
            )
        }
        composable<Destination.WorkWithQty> { ProductQtyScreen(onBack = back) }
        composable<Destination.WorkWithPosm> { PosmCheckScreen(onBack = back) }
        composable<Destination.WorkWithFeedback> { CustomerFeedbackScreen(onBack = back) }
        composable<Destination.WorkWithMarket> {
            MarketInfoScreen(onBack = back, onOpen = { v, s -> nav.navigate(Destination.WorkWithSurvey(v, s)) })
        }
        composable<Destination.WorkWithSurvey> { CompetitorSurveyScreen(onBack = back) }

        composable<Destination.Edac> {
            EdacHomeScreen(
                onBack = back,
                onOpenTraining = { nav.navigate(Destination.EdacTraining(it)) },
                onOpenResult = { nav.navigate(Destination.EdacResult(it)) },
                onOpenCriteria = { nav.navigate(Destination.EdacCriteria) },
            )
        }
        composable<Destination.EdacCriteria> { EdacCriteriaScreen(onBack = back) }
        composable<Destination.EdacTraining> {
            EdacTrainingScreen(
                onBack = back,
                onOpenStep = { id, step -> nav.navigate(edacStep(id, step)) },
                onOpenResult = { nav.navigate(Destination.EdacResult(it)) },
            )
        }
        composable<Destination.EdacTrainingStep> {
            EdacStepScreen(
                onBack = back,
                onOpenOutlet = { id, step, customer -> nav.navigate(edacStep(id, step, customer)) },
            )
        }
        composable<Destination.EdacFinish> { EdacFinishScreen(onBack = back, onDone = back) }
        composable<Destination.EdacResult> { EdacResultScreen(onBack = back) }

        // On a wide screen the lists below open their items beside them (ListDetail);
        // on a phone, as their own destinations. Closing a pane reloads the list, which
        // on a phone happens by itself when the list resumes.
        composable<Destination.RouteList> {
            val routes: RoutesViewModel = hiltViewModel()
            ListDetail(
                list = { open -> RoutesScreen(onBack = back, onOpen = open, viewModel = routes) },
                detail = { id, close -> RouteDetailScreen(routeId = id, onBack = close) },
                openAlone = { nav.navigate(Destination.RouteDetail(it)) },
                onClose = routes::refresh,
            )
        }
        composable<Destination.RouteDetail> { entry ->
            RouteDetailScreen(routeId = entry.toRoute<Destination.RouteDetail>().routeId, onBack = back)
        }

        composable<Destination.Report> {
            ReportScreen(
                onBack = back,
                onOpenTraining = { id, finished ->
                    nav.navigate(if (finished) Destination.EdacResult(id) else Destination.EdacTraining(id))
                },
            )
        }

        // One destination for the team's plans and the manager's own: the same
        // board, opened with a different filter.
        composable<Destination.Plans> { entry ->
            val mine = entry.toRoute<Destination.Plans>().mine
            val plans: TeamPlansViewModel = hiltViewModel()
            ListDetail(
                list = { open ->
                    TeamPlansScreen(
                        onBack = back,
                        onOpen = open,
                        onAssign = { nav.navigate(Destination.AssignPlan(self = mine)) },
                        viewModel = plans,
                    )
                },
                detail = { id, close ->
                    WorkPlanDetailScreen(
                        planId = id,
                        onBack = close,
                        onEdit = { nav.navigate(Destination.AssignPlan(editId = it)) },
                    )
                },
                openAlone = { nav.navigate(Destination.PlanDetail(it)) },
                onClose = plans::refresh,
            )
        }
        composable<Destination.AssignPlan> { AssignWorkPlanScreen(onDone = back, onBack = back) }
        composable<Destination.PlanDetail> { entry ->
            WorkPlanDetailScreen(
                planId = entry.toRoute<Destination.PlanDetail>().planId,
                onBack = back,
                onEdit = { nav.navigate(Destination.AssignPlan(editId = it)) },
            )
        }

        composable<Destination.LeaveApprovals> {
            LeaveApprovalScreen(onBack = back, onOpenCalendar = { nav.navigate(Destination.LeaveCalendar) })
        }
        composable<Destination.LeaveCalendar> { LeaveCalendarScreen(onBack = back) }
        composable<Destination.DisplayResultApprovals> { DisplayResultApprovalScreen(onBack = back) }
        composable<Destination.CustomerApprovals> {
            val customers: CustomerApprovalViewModel = hiltViewModel()
            ListDetail(
                list = { open -> CustomerApprovalScreen(onBack = back, onOpen = open, viewModel = customers) },
                // The detail closes itself once a ruling is made, so the list reloads then.
                detail = { id, close ->
                    CustomerApprovalDetailScreen(customerId = id, onBack = close)
                },
                openAlone = { nav.navigate(Destination.CustomerApproval(it)) },
                onClose = customers::refresh,
            )
        }
        composable<Destination.CustomerApproval> { entry ->
            CustomerApprovalDetailScreen(customerId = entry.toRoute<Destination.CustomerApproval>().customerId, onBack = back)
        }
        composable<Destination.TradeApprovals> { TradeApprovalScreen(onBack = back) }
    }
}

internal fun destinationOf(target: ApprovalTarget): Destination = when (target) {
    ApprovalTarget.Leave -> Destination.LeaveApprovals
    ApprovalTarget.Customer -> Destination.CustomerApprovals
    is ApprovalTarget.Trade -> Destination.TradeApprovals(target.kind)
    ApprovalTarget.WorkPlan -> Destination.Plans(WorkPlanStatus.SUBMITTED)
    ApprovalTarget.DisplayResult -> Destination.DisplayResultApprovals
}

internal fun destinationOf(target: TaskTarget): Destination = when (target) {
    TaskTarget.TEAM_PLANS -> Destination.Plans()
    TaskTarget.MY_PLANS -> Destination.Plans(mine = true)
    TaskTarget.ASSIGN -> Destination.AssignPlan()
    TaskTarget.WORK_WITH -> Destination.WorkWith
    TaskTarget.ROUTES -> Destination.RouteList
    TaskTarget.EDAC -> Destination.Edac
    TaskTarget.NOTES -> destinationOf(PersonalTarget.NOTES)
    TaskTarget.STOCK -> Destination.Stock
    TaskTarget.SALES_FOCUS -> Destination.SalesFocus
    TaskTarget.EDIT_CUSTOMERS -> Destination.TeamCustomers
    TaskTarget.TARGETS -> Destination.Targets
}

internal fun destinationOf(target: PersonalTarget): Destination = when (target) {
    PersonalTarget.WORK_DAY -> Destination.WorkDay
    PersonalTarget.LEAVE -> Destination.MyLeave
    PersonalTarget.NOTES -> Destination.WorkNotes
    PersonalTarget.NOTIFICATIONS -> Destination.Notifications
    PersonalTarget.PASSWORD -> Destination.Password
    PersonalTarget.SETTINGS -> Destination.Settings
}

/** Where a bell entry leads: the request to rule on, or the manager's own item. */
internal fun destinationOf(n: AppNotification): Destination? = when (n.kind) {
    NotificationKind.TEAM_LEAVE -> Destination.LeaveApprovals
    NotificationKind.TEAM_CUSTOMER -> Destination.CustomerApproval(n.sourceId)
    NotificationKind.TEAM_TRADE -> Destination.TradeApprovals(
        when {
            n.title.startsWith("Đăng ký tích lũy") -> TradeKind.LOYALTY
            n.title.startsWith("Đăng ký POSM") -> TradeKind.POSM
            else -> TradeKind.DISPLAY
        },
    )
    NotificationKind.TEAM_WORK_PLAN, NotificationKind.WORK_PLAN -> Destination.PlanDetail(n.sourceId)
    NotificationKind.LEAVE_RESULT -> destinationOf(PersonalTarget.LEAVE)
    NotificationKind.OTHER -> null
}

/** One step of a visit made alongside a rep. */
private fun inStore(step: InStoreStep, visitId: String): Destination = when (step) {
    InStoreStep.STOCK -> Destination.WorkWithQty(visitId, QtyMode.COUNT)
    InStoreStep.ORDER -> Destination.WorkWithQty(visitId, QtyMode.ORDER)
    InStoreStep.POSM -> Destination.WorkWithPosm(visitId)
    InStoreStep.MARKET -> Destination.WorkWithMarket(visitId)
    InStoreStep.FEEDBACK -> Destination.WorkWithFeedback(visitId)
}

/** A coaching step, or the finish when the steps are done. */
private fun edacStep(trainingId: String, step: EdacStep, customerId: String? = null): Destination =
    if (step == EdacStep.FINISH) {
        Destination.EdacFinish(trainingId)
    } else {
        Destination.EdacTrainingStep(trainingId, step.index, customerId)
    }

/** Where a tapped push opens; the screen names are the ones the edge functions send. */
private fun pushDestination(screen: String): Destination? = when {
    screen == "approval_leave" -> Destination.LeaveApprovals
    screen == "approval_customer" -> Destination.CustomerApprovals
    screen.startsWith("approval_trade_") -> Destination.TradeApprovals(screen.removePrefix("approval_trade_"))
    else -> null
}
