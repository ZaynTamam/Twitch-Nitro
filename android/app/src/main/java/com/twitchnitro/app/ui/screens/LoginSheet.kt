package com.twitchnitro.app.ui.screens

import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.twitchnitro.app.data.NitroRepository
import com.twitchnitro.app.ui.theme.NitroColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoginSheet(
    state: LoginFlowState,
    signedInUser: String?,
    onClientIdChange: (String) -> Unit,
    onStartPkceSignIn: () -> Unit,
    onAuthorizeUrlLaunched: () -> Unit,
    onSignOut: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val hasDefaultClientId = NitroRepository.hasDefaultClientId()

    LaunchedEffect(state.pendingAuthorizeUrl) {
        val url = state.pendingAuthorizeUrl ?: return@LaunchedEffect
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

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = NitroColors.Surface,
        contentColor = NitroColors.TextPrimary,
        scrimColor = NitroColors.CanvasBlack.copy(alpha = 0.72f),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = if (signedInUser != null) "Twitch account" else "Sign in with Twitch",
                style = MaterialTheme.typography.titleLarge,
            )

            Spacer(modifier = Modifier.height(8.dp))

            if (signedInUser != null) {
                Text(
                    text = "Signed in as $signedInUser. OAuth tokens are encrypted with Android Keystore in Jetpack DataStore.",
                    style = MaterialTheme.typography.bodySmall,
                    color = NitroColors.TextSecondary,
                )
                Spacer(modifier = Modifier.height(20.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Button(
                        onClick = {
                            onSignOut()
                            onDismiss()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NitroColors.SurfaceElevated,
                            contentColor = NitroColors.LiveRed,
                        ),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f).height(48.dp),
                    ) {
                        Text("Sign out")
                    }
                }
            } else {
                if (hasDefaultClientId) {
                    Text(
                        text = "Sign in with your Twitch account to sync Following and chat with communities.",
                        style = MaterialTheme.typography.bodySmall,
                        color = NitroColors.TextSecondary,
                    )
                } else {
                    Text(
                        text = "Uses OAuth 2.0 Authorization Code with PKCE (Public client, no client secret). Register the redirect URI below in your Twitch Developer Console app.",
                        style = MaterialTheme.typography.bodySmall,
                        color = NitroColors.TextSecondary,
                    )
                    Spacer(modifier = Modifier.height(12.dp))

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(NitroColors.Background, RoundedCornerShape(8.dp))
                            .border(0.5.dp, NitroColors.Hairline, RoundedCornerShape(8.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = "Redirect URI",
                            style = MaterialTheme.typography.labelMedium,
                            color = NitroColors.TextSecondary,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = NitroRepository.OAUTH_REDIRECT_URI,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            color = NitroColors.TextPrimary,
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    OutlinedTextField(
                        value = state.clientIdInput,
                        onValueChange = onClientIdChange,
                        label = { Text("Twitch Client ID") },
                        isError = state.errorText != null,
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = NitroColors.TwitchPurpleActive,
                            unfocusedBorderColor = NitroColors.HairlineStrong,
                            errorBorderColor = NitroColors.ErrorText,
                            focusedTextColor = NitroColors.TextPrimary,
                            unfocusedTextColor = NitroColors.TextPrimary,
                            focusedLabelColor = NitroColors.TwitchPurpleActive,
                            unfocusedLabelColor = NitroColors.TextSecondary,
                            errorLabelColor = NitroColors.ErrorText,
                            cursorColor = NitroColors.TwitchPurpleActive,
                            errorCursorColor = NitroColors.ErrorText,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                if (state.statusText != null && state.errorText == null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = state.statusText,
                        style = MaterialTheme.typography.bodySmall,
                        color = NitroColors.TextSecondary,
                    )
                }

                if (state.errorText != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = state.errorText,
                        style = MaterialTheme.typography.bodySmall,
                        color = NitroColors.ErrorText,
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                Button(
                    onClick = onStartPkceSignIn,
                    enabled = !state.isLoading,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NitroColors.TwitchPurplePrimary,
                        contentColor = androidx.compose.ui.graphics.Color.White,
                        disabledContainerColor = NitroColors.InputSurface,
                        disabledContentColor = NitroColors.TextMuted,
                    ),
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                ) {
                    Text(if (state.isLoading) "Authorizing..." else "Continue with Twitch")
                }
            }
        }
    }
}
