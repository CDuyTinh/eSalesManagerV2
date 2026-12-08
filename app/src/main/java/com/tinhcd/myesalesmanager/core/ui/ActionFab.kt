package com.tinhcd.myesalesmanager.core.ui

import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

/**
 * A screen's main action as an extended FAB, named for TalkBack on the button
 * itself: Material draws the label inside an animation, so while it is still
 * coming in (or when the button is collapsed) the button alone would be read
 * as an unnamed "button".
 */
@Composable
fun ActionFab(label: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier) {
    ExtendedFloatingActionButton(
        onClick = onClick,
        icon = { Icon(icon, contentDescription = null) },
        text = { Text(label) },
        modifier = modifier.semantics { contentDescription = label },
    )
}
