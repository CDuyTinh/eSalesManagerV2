package com.tinhcd.myesalesmanager.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tinhcd.myesalesmanager.R
import com.tinhcd.myesalesmanager.core.ui.SubScreen

/** Cài đặt: how the app looks, which language it speaks, and whether it locks, on this phone. Kept on the phone, not the account. */
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    SubScreen(title = stringResource(R.string.personal_settings), onBack = onBack) { padding ->
        Column(
            modifier = Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.settings_appearance), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            AppearanceCard()
            Text(stringResource(R.string.settings_language), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            LanguageCard()
            Text(stringResource(R.string.settings_security), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            AppLockCard()
        }
    }
}
