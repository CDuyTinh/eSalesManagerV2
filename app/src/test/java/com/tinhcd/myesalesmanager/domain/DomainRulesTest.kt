package com.tinhcd.myesalesmanager.domain

import com.tinhcd.myesalesmanager.domain.model.ApprovalStatus
import com.tinhcd.myesalesmanager.domain.model.Decision
import com.tinhcd.myesalesmanager.domain.model.EdacStep
import com.tinhcd.myesalesmanager.domain.model.NotificationKind
import com.tinhcd.myesalesmanager.domain.model.ReportKind
import com.tinhcd.myesalesmanager.domain.model.StaffBrief
import com.tinhcd.myesalesmanager.domain.model.TeamWorkPlan
import com.tinhcd.myesalesmanager.domain.model.TradeKind
import com.tinhcd.myesalesmanager.domain.model.WorkPlanStatus
import com.tinhcd.myesalesmanager.domain.model.isOpen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The small rules the screens lean on: codes from the server, and what may be done. */
class DomainRulesTest {

    @Test
    fun `codes the server sends map to their values, and an unknown one to a safe default`() {
        assertEquals(ApprovalStatus.REJECTED, ApprovalStatus.of("rejected"))
        // A status this build does not know is shown as waiting, the state that
        // still lets the manager act, not silently as decided.
        assertEquals(ApprovalStatus.PENDING, ApprovalStatus.of("escalated"))
        assertEquals(WorkPlanStatus.DRAFT, WorkPlanStatus.of(null))
        assertEquals(ReportKind.DAILY_TRACKING, ReportKind.of("tracking"))
        assertEquals(ReportKind.ACTIVITIES, ReportKind.of("unknown"))
        assertEquals(NotificationKind.OTHER, NotificationKind.of("new_kind"))
    }

    @Test
    fun `an unknown sign-up kind is no kind, not a guess`() {
        assertEquals(TradeKind.LOYALTY, TradeKind.of("loyalty"))
        assertNull(TradeKind.of("rebate"))
    }

    @Test
    fun `a refusal needs a reason, an approval does not`() {
        assertTrue(Decision(approve = true).isValid)
        assertFalse(Decision(approve = false).isValid)
        assertFalse(Decision(approve = false, note = "   ").isValid)
        assertTrue(Decision(approve = false, note = "Thiếu ảnh").isValid)
    }

    @Test
    fun `each EDAC step opens once the one before is finished`() {
        assertFalse(EdacStep.DEMONSTRATE.isOpen(currentStep = 2))
        assertTrue(EdacStep.DEMONSTRATE.isOpen(currentStep = 3))
        assertEquals(EdacStep.END_OF_DAY, EdacStep.of(6))
    }

    @Test
    fun `evaluation opens with apply, so the two run side by side`() {
        assertTrue(EdacStep.EVALUATE.isOpen(currentStep = EdacStep.APPLY.index))
        assertFalse(EdacStep.EVALUATE.isOpen(currentStep = EdacStep.DEMONSTRATE.index))
    }

    @Test
    fun `a plan is assigned when someone other than its rep wrote it`() {
        val rep = StaffBrief("s1", "nvbh01", "Trần Văn Nam")
        val manager = StaffBrief("m1", "gs01", "Nguyễn Văn Giám")

        assertTrue(plan(salesperson = rep, author = manager).isAssigned)
        assertFalse(plan(salesperson = rep, author = rep).isAssigned)
    }

    private fun plan(salesperson: StaffBrief, author: StaffBrief) = TeamWorkPlan(
        id = "w1", salesperson = salesperson, author = author, assignedByMe = false,
        categoryName = "", objectKind = null, content = "", place = null,
        fromAt = "", toAt = "", status = WorkPlanStatus.APPROVED,
        result = null, reason = null, objectCount = 0,
    )
}
