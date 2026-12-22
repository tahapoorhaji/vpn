package com.vegavpn.android.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.mikepenz.aboutlibraries.ui.compose.android.produceLibraries
import com.mikepenz.aboutlibraries.ui.compose.m3.LibrariesContainer
import com.vegavpn.core.designsystem.R as DsR
import com.vegavpn.core.designsystem.VegaColors
import com.vegavpn.core.designsystem.VegaIcons
import com.vegavpn.core.designsystem.VegaScreenScaffold
import com.vegavpn.core.designsystem.VegaSectionHeader
import com.vegavpn.core.designsystem.VegaSkeletonCard
import com.vegavpn.core.designsystem.VegaTokens

@Composable
fun AboutLicensesScreen() {
    val libraries by produceLibraries()
    VegaScreenScaffold {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = VegaTokens.SpaceLg, vertical = VegaTokens.SpaceMd),
        ) {
            VegaSectionHeader(title = stringResource(DsR.string.about_title), icon = VegaIcons.Info)
            Text(
                stringResource(DsR.string.about_subtitle),
                style = MaterialTheme.typography.labelMedium,
                color = VegaColors.EmeraldGlow,
            )
            Spacer(Modifier.height(VegaTokens.SpaceSm))
            val libs = libraries
            if (libs == null) {
                VegaSkeletonCard(height = VegaTokens.MinTouchTarget * 2)
                Spacer(Modifier.height(VegaTokens.SpaceSm))
                VegaSkeletonCard(height = VegaTokens.MinTouchTarget * 2)
            } else {
                LibrariesContainer(
                    libraries = { libs },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}
