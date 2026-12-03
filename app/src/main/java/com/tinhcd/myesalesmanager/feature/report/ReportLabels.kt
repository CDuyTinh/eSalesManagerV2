package com.tinhcd.myesalesmanager.feature.report

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.tinhcd.myesalesmanager.R
import com.tinhcd.myesalesmanager.domain.model.LastActivity
import com.tinhcd.myesalesmanager.domain.model.PunchPhoto

/** What a rep last did, in the app's language; an unknown kind reads as sent. */
@Composable
fun LastActivity.label(): String = when (kind) {
    "clock_check_in" -> stringResource(R.string.punch_clock_in)
    "clock_check_out" -> stringResource(R.string.punch_clock_out)
    "check_in" -> "Check-in"
    "check_out" -> "Check-out"
    "order" -> stringResource(R.string.activity_order)
    "gps" -> stringResource(R.string.activity_gps)
    else -> kind
}

/** Which punch a depot photo was taken at. */
@Composable
fun PunchPhoto.label(): String =
    stringResource(if (type == "check_in") R.string.punch_clock_in else R.string.punch_clock_out)
