package com.tinhcd.myesalesmanager.feature.common

import com.tinhcd.myesalesmanager.domain.model.ChartRange
import com.tinhcd.myesalesmanager.domain.model.MemberFigures
import com.tinhcd.myesalesmanager.domain.model.Position
import com.tinhcd.myesalesmanager.domain.model.ProductTarget
import com.tinhcd.myesalesmanager.domain.model.SalesPoint
import com.tinhcd.myesalesmanager.domain.model.StaffBrief
import com.tinhcd.myesalesmanager.domain.model.TeamDashboard
import com.tinhcd.myesalesmanager.domain.model.TeamMember
import com.tinhcd.myesalesmanager.domain.model.TeamMonth
import com.tinhcd.myesalesmanager.domain.model.TeamToday
import com.tinhcd.myesalesmanager.domain.model.TeamWorkPlan
import com.tinhcd.myesalesmanager.domain.model.WorkObjectKind
import com.tinhcd.myesalesmanager.domain.model.WorkPlanStatus
import java.time.LocalDate

/**
 * A team and its figures for the screens' previews, which the screenshot tests
 * draw. Fixed, down to the date: a picture must come out the same every day.
 * Shaped after the demo data the database seeds.
 */
internal object PreviewSamples {

    val day: LocalDate = LocalDate.of(2026, 12, 7)

    val team = listOf(
        TeamMember("r1", "nvbh01", "Nguyễn Văn An", Position.SR, null, null, supervisorId = "s1"),
        TeamMember("r2", "nvbh02", "Trần Thị Bình", Position.SR, null, null, supervisorId = "s1"),
        TeamMember("r3", "nvbh03", "Lê Hoàng Cường", Position.SR, null, null, supervisorId = "s1"),
        TeamMember("r4", "nvbh04", "Phạm Thu Dung", Position.SR, null, null, supervisorId = "s1"),
    )

    private fun member(m: TeamMember, today: Long, orders: Int, visits: Int, month: Long, target: Long) = MemberFigures(
        id = m.id, code = m.code, name = m.fullName, todayRevenue = today, todayOrders = orders, todayVisits = visits,
        todayPlanned = 12, monthRevenue = month, monthOrders = orders * 6, revenueTarget = target,
    )

    val dashboard = TeamDashboard(
        date = day.toString(),
        teamSize = team.size,
        today = TeamToday(
            revenue = 18_450_000, orderCount = 23, visitDone = 38, visitPlanned = 48, skuPerOrder = 4.6, activeReps = 4,
        ),
        month = TeamMonth(
            revenue = 412_800_000, revenueTarget = 600_000_000, orderCount = 412, orderTarget = 520,
            visitDone = 236, visitPlanned = 288, skuPerOrder = 4.3, vpo = 1_002_000, newCustomers = 6,
        ),
        members = listOf(
            member(team[1], 5_920_000, 7, 11, 128_400_000, 150_000_000),
            member(team[0], 4_870_000, 6, 10, 112_600_000, 150_000_000),
            member(team[3], 4_310_000, 6, 9, 96_300_000, 150_000_000),
            member(team[2], 3_350_000, 4, 8, 75_500_000, 150_000_000),
        ),
        charts = mapOf(
            ChartRange.THIS_WEEK to listOf(
                SalesPoint("T2", 16_200_000), SalesPoint("T3", 21_400_000), SalesPoint("T4", 17_900_000),
                SalesPoint("T5", 24_100_000), SalesPoint("T6", 19_800_000), SalesPoint("T7", 12_300_000),
                SalesPoint("CN", 18_450_000),
            ),
        ),
        productTargets = listOf(
            ProductTarget(isGroup = true, name = "Nước giải khát", target = 360_000_000, actual = 261_500_000),
            ProductTarget(isGroup = true, name = "Bánh kẹo", target = 240_000_000, actual = 151_300_000),
        ),
    )

    private fun brief(m: TeamMember) = StaffBrief(m.id, m.code, m.fullName)

    private fun plan(id: String, rep: TeamMember, content: String, from: String, to: String, status: WorkPlanStatus) =
        TeamWorkPlan(
            id = id, salesperson = brief(rep), author = brief(rep), assignedByMe = false,
            categoryName = "Viếng thăm khách hàng", objectKind = WorkObjectKind.CUSTOMER, content = content,
            place = null, fromAt = from, toAt = to, status = status, result = null, reason = null, objectCount = 3,
        )

    val plans = listOf(
        plan(
            "w1", team[0], "Kiểm tra trưng bày Tết tại 3 điểm bán", "2026-12-08T01:00:00+00:00",
            "2026-12-08T04:00:00+00:00", WorkPlanStatus.SUBMITTED,
        ),
        plan(
            "w2", team[1], "Thu hồi hàng cận date", "2026-12-08T07:00:00+00:00",
            "2026-12-08T09:00:00+00:00", WorkPlanStatus.SUBMITTED,
        ),
        plan(
            "w3", team[2], "Mở mới 2 khách hàng khu chợ Bà Chiểu", "2026-12-07T02:00:00+00:00",
            "2026-12-07T05:00:00+00:00", WorkPlanStatus.APPROVED,
        ),
    )
}
