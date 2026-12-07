package com.tinhcd.myesalesmanager.feature

import com.tinhcd.myesalesmanager.core.ui.AppStrings
import io.mockk.every
import io.mockk.mockk

/**
 * AppStrings that answers with the resource id and its arguments instead of
 * text, so a test can say which message a screen showed without depending on
 * its wording or language: strings(R.string.mgv_42, "KH001") is
 * "#<id>[KH001]", and [said] builds the same for the assertion.
 */
fun echoStrings(): AppStrings = mockk {
    every { this@mockk.invoke(any(), *anyVararg()) } answers {
        val id = firstArg<Int>()
        val args = (invocation.args.getOrNull(1) as? Array<*>)?.toList().orEmpty()
        said(id, *args.toTypedArray())
    }
}

/** What [echoStrings] returns for [id] with [args]. */
fun said(id: Int, vararg args: Any?): String = if (args.isEmpty()) "#$id" else "#$id${args.toList()}"
