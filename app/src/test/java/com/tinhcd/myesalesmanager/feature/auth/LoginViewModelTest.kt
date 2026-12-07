package com.tinhcd.myesalesmanager.feature.auth

import com.tinhcd.myesalesmanager.R
import com.tinhcd.myesalesmanager.domain.AppError
import com.tinhcd.myesalesmanager.domain.DataResult
import com.tinhcd.myesalesmanager.domain.model.Manager
import com.tinhcd.myesalesmanager.domain.model.Position
import com.tinhcd.myesalesmanager.domain.repository.AuthRepository
import com.tinhcd.myesalesmanager.domain.usecase.SignInUseCase
import com.tinhcd.myesalesmanager.feature.echoStrings
import com.tinhcd.myesalesmanager.feature.said
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Signing in, and what each refusal from the sign-in is said as. */
@OptIn(ExperimentalCoroutinesApi::class)
class LoginViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val auth = mockk<AuthRepository>()
    private val me = Manager("m1", "gs01", "Nguyễn Văn Giám", Position.SS, "b0", "NPP01", "NPP Trung Tâm")

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun open() = LoginViewModel(echoStrings(), SignInUseCase(auth))

    private fun TestScope.signInFailing(error: AppError): String? {
        coEvery { auth.signIn(any(), any()) } returns DataResult.Failure(error)
        val vm = open()
        vm.onUsernameChange("gs01")
        vm.onPasswordChange("x")
        vm.submit()
        advanceUntilIdle()
        return vm.state.value.error
    }

    @Test
    fun `nothing is sent until both fields are filled`() = runTest(dispatcher) {
        val vm = open()
        vm.onUsernameChange("  ")
        vm.onPasswordChange("x")

        vm.submit()
        advanceUntilIdle()

        assertFalse(vm.state.value.canSubmit)
        coVerify(exactly = 0) { auth.signIn(any(), any()) }
    }

    @Test
    fun `the user name is trimmed and a good sign-in is noted`() = runTest(dispatcher) {
        coEvery { auth.signIn("gs01", "x") } returns DataResult.Success(me)
        val vm = open()
        vm.onUsernameChange(" gs01 ")
        vm.onPasswordChange("x")

        vm.submit()
        advanceUntilIdle()

        assertTrue(vm.state.value.signedIn)
        assertFalse(vm.state.value.loading)
    }

    @Test
    fun `each refusal is said in the manager's words`() = runTest(dispatcher) {
        assertEquals(said(R.string.mlg_1), signInFailing(AppError.Auth("invalid_credentials")))
        assertEquals(said(R.string.mlg_2), signInFailing(AppError.Auth("account_not_provisioned")))
        assertEquals(said(R.string.mlg_3), signInFailing(AppError.Auth("not_a_manager")))
        assertEquals(said(R.string.mlg_4), signInFailing(AppError.Auth("profile_unavailable")))
        assertEquals(said(R.string.mlg_5), signInFailing(AppError.Auth("something_new")))
        assertEquals(said(R.string.error_network), signInFailing(AppError.Network()))
        assertEquals(said(R.string.error_server_code, 503), signInFailing(AppError.Server(503)))
        assertEquals(said(R.string.error_server), signInFailing(AppError.Server()))
        assertEquals("Lỗi lạ", signInFailing(AppError.Unknown("Lỗi lạ")))
        assertEquals(said(R.string.error_unknown), signInFailing(AppError.Unknown(" ")))
    }

    @Test
    fun `typing again clears the error`() = runTest(dispatcher) {
        coEvery { auth.signIn(any(), any()) } returns DataResult.Failure(AppError.Auth("invalid_credentials"))
        val vm = open()
        vm.onUsernameChange("gs01")
        vm.onPasswordChange("x")
        vm.submit()
        advanceUntilIdle()

        vm.onPasswordChange("xy")

        assertNull(vm.state.value.error)
    }
}
