package com.vegavpn.android.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.vegavpn.core.designsystem.LocalVegaColors
import com.vegavpn.core.designsystem.R as DsR
import com.vegavpn.core.designsystem.TitaniumCard
import com.vegavpn.core.designsystem.VegaColors
import com.vegavpn.core.designsystem.VegaFilterChip
import com.vegavpn.core.designsystem.VegaIcons
import com.vegavpn.core.designsystem.VegaPrimaryButton
import com.vegavpn.core.designsystem.VegaScreenScaffold
import com.vegavpn.core.designsystem.VegaTokens
import com.vegavpn.core.model.AppLanguage

@Composable
fun OnboardingScreen(
    selectedLanguage: AppLanguage,
    onSelectLanguage: (AppLanguage) -> Unit,
    onFinish: () -> Unit,
) {
    val ext = LocalVegaColors.current
    VegaScreenScaffold {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(VegaTokens.SpaceXl),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(84.dp)
                    .clip(CircleShape)
                    .background(ext.accentSoft)
                    .border(1.dp, ext.accent.copy(alpha = 0.42f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(VegaIcons.ShieldCheck, contentDescription = null, tint = ext.glow, modifier = Modifier.size(44.dp))
            }
            Spacer(Modifier.height(16.dp))
            Text(
                stringResource(DsR.string.brand_name),
                style = MaterialTheme.typography.displayLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(DsR.string.brand_tagline),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(VegaTokens.SpaceXl))
            TitaniumCard(modifier = Modifier.fillMaxWidth(), hero = true) {
                Text(
                    stringResource(DsR.string.onboarding_modes_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(VegaTokens.SpaceSm))
                Text(
                    stringResource(DsR.string.onboarding_mode_vpn),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(DsR.string.onboarding_mode_split),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(VegaTokens.SpaceMd))
                Text(
                    stringResource(DsR.string.onboarding_privacy_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = ext.glow,
                )
            }
            Spacer(Modifier.height(VegaTokens.SpaceLg))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AppLanguage.entries.forEach { lang ->
                    VegaFilterChip(
                        label = lang.nativeName,
                        selected = selectedLanguage == lang,
                        onClick = { onSelectLanguage(lang) },
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
            VegaPrimaryButton(
                text = stringResource(DsR.string.onboarding_start),
                onClick = onFinish,
                icon = VegaIcons.ArrowRight,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
