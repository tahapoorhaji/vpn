package com.vegavpn.android.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mikepenz.aboutlibraries.ui.compose.m3.LibrariesContainer
import com.vegavpn.core.designsystem.R as DsR
import com.vegavpn.core.designsystem.VegaColors

@Composable
fun AboutLicensesScreen() {
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(10.dp))
        Text(stringResource(DsR.string.about_title), style = MaterialTheme.typography.headlineMedium)
        Text(
            stringResource(DsR.string.about_subtitle),
            style = MaterialTheme.typography.labelMedium,
            color = VegaColors.EmeraldGlow,
        )
        Spacer(Modifier.height(8.dp))
        LibrariesContainer(modifier = Modifier.fillMaxSize())
    }
}
