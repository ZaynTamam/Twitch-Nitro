package com.twitchnitro.app.ui.screens

import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.twitchnitro.app.data.NitroRepository
import com.twitchnitro.app.ui.components.ChannelAvatar
import com.twitchnitro.app.ui.theme.NitroColors

/**
 * Twitch-styled Profile / Account screen containing ONLY real, working actions
 * (Sign in with Twitch OAuth PKCE, Client ID configuration, account status, Sign out).
 * Creator/promo actions (Stream Manager, Analytics, Try Ad-Free, Recap) are omitted intentionally.
 */
@Composable
fun ProfileScreen(
    state: HomeUiState,
    onClientIdChange: (String) -> Unit,
    onStartPkceSignIn: () -> Unit,
    onAuthorizeUrlLaunched: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val creds = state.credentials
    val loginFlow = state.loginFlow

    LaunchedEffect(loginFlow.pendingAuthorizeUrl) {
        val url = loginFlow.pendingAuthorizeUrl ?: return@LaunchedEffect
        onAuthorizeUrlLaunched()
        try {
            CustomTabsIntent.Builder()
                .setShowTitle(true)
                .build()
                .launchUrl(context, Uri.parse(url))
        } catch (_: Throwable) {
            // Browser not available on device.
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(NitroColors.Background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 16.dp),
    ) {
        Text(
            text = "Profile",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = NitroColors.TextPrimary,
        )

        Spacer(modifier = Modifier.height(20.dp))

        // Header row matching official Twitch profile header aesthetics
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ChannelAvatar(
                displayName = creds?.displayName ?: "Guest",
                avatarUrl = "",
                size = 56.dp,
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = creds?.displayName ?: "Not signed in",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = NitroColors.TextPrimary,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (creds != null) "@${creds.login}" else "Sign in to load Following and send chat.",
                    fontSize = 13.5.sp,
                    color = NitroColors.TextSecondary,
                )
            }
        }

        Spacer(modifier = Modifier.height(20.dp))
        HorizontalDivider(thickness = 0.5.dp, color = NitroColors.Hairline)
        Spacer(modifier = Modifier.height(20.dp))

        if (creds != null) {
            Text(
                text = "Account",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = NitroColors.TextPrimary,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "OAuth tokens are encrypted locally with Android Keystore and Jetpack DataStore.",
                style = MaterialTheme.typography.bodySmall,
                color = NitroColors.TextSecondary,
            )
            Spacer(modifier = Modifier.height(20.dp))
            Button(
                onClick = onSignOut,
                colors = ButtonDefaults.buttonColors(
                    containerColor = NitroColors.InputSurface,
                    contentColor = NitroColors.LiveRed,
                ),
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier.fillMaxWidth().height(44.dp),
            ) {
                Text("Sign out", fontWeight = FontWeight.SemiBold)
            }
        } else {
            Text(
                text = "Sign in with Twitch",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = NitroColors.TextPrimary,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Uses OAuth 2.0 Authorization Code with PKCE (Public client, no client secret). Register this redirect URI in your Twitch Developer Console app:",
                style = MaterialTheme.typography.bodySmall,
                color = NitroColors.TextSecondary,
            )
            Spacer(modifier = Modifier.height(12.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(NitroColors.Surface, RoundedCornerShape(8.dp))
                    .border(0.5.dp, NitroColors.Hairline, RoundedCornerShape(8.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "Redirect URI",
                    style = MaterialTheme.typography.labelMedium,
                    color = NitroColors.TextMuted,
                )
                Text(
                    text = NitroRepository.OAUTH_REDIRECT_URI,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    color = NitroColors.TextPrimary,
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            OutlinedTextField(
                value = loginFlow.clientIdInput,
                onValueChange = onClientIdChange,
                label = { Text("Twitch Client ID") },
                singleLine = true,
                shape = RoundedCornerShape(8.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = NitroColors.TwitchPurpleActive,
                    unfocusedBorderColor = NitroColors.HairlineStrong,
                    focusedTextColor = NitroColors.TextPrimary,
                    unfocusedTextColor = NitroColors.TextPrimary,
                    focusedLabelColor = NitroColors.TwitchPurpleActive,
                    unfocusedLabelColor = NitroColors.TextSecondary,
                    cursorColor = NitroColors.TwitchPurpleActive,
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            if (loginFlow.statusText != null && loginFlow.errorText == null) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = loginFlow.statusText,
                    style = MaterialTheme.typography.bodySmall,
                    color = NitroColors.TextSecondary,
                )
            }

            if (loginFlow.errorText != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = loginFlow.errorText,
                    style = MaterialTheme.typography.bodySmall,
                    color = NitroColors.LiveRed,
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Button(
                onClick = onStartPkceSignIn,
                enabled = !loginFlow.isLoading,
                colors = ButtonDefaults.buttonColors(
                    containerColor = NitroColors.TwitchPurplePrimary,
                    contentColor = Color.White,
                    disabledContainerColor = NitroColors.InputSurface,
                    disabledContentColor = NitroColors.TextMuted,
                ),
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier.fillMaxWidth().height(44.dp),
            ) {
                Text(
                    text = if (loginFlow.isLoading) "Authorizing..." else "Continue in browser",
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}
