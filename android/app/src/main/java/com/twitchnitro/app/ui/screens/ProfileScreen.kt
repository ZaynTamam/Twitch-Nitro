package com.twitchnitro.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.twitchnitro.app.data.AppSettings
import com.twitchnitro.app.data.DefaultQualityPref
import com.twitchnitro.app.data.LivePreviewMode
import com.twitchnitro.app.data.NitroRepository
import com.twitchnitro.app.data.StartTab
import com.twitchnitro.app.ui.components.ChannelAvatar
import com.twitchnitro.app.ui.theme.NitroColors
import kotlinx.coroutines.delay

/**
 * Consumer-friendly Twitch-modern Profile screen:
 * - Edge-to-edge flat `#9146FF` top banner behind status bar with overlapping 72dp avatar
 * - Clean primary `"Continue with Twitch"` pill CTA (or account header + `"Sign out"` when signed in)
 * - Technical OAuth PKCE settings tucked inside a collapsible `Developer / Custom Client ID` card.
 */
@Composable
fun ProfileScreen(
    state: HomeUiState,
    appSettings: AppSettings = AppSettings(),
    bottomContentPadding: Dp = 96.dp,
    onSetAmoledBlack: (Boolean) -> Unit = {},
    onSetStartTab: (StartTab) -> Unit = {},
    onSetDefaultWifiQuality: (DefaultQualityPref) -> Unit = {},
    onSetDefaultCellularQuality: (DefaultQualityPref) -> Unit = {},
    onSetLivePreviewMode: (LivePreviewMode) -> Unit = {},
    onClientIdChange: (String) -> Unit,
    onStartPkceSignIn: () -> Unit,
    onAuthorizeUrlLaunched: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val creds = state.credentials
    val loginFlow = state.loginFlow
    val hasDefaultClientId = NitroRepository.hasDefaultClientId()

    var developerExpanded by rememberSaveable { mutableStateOf(false) }
    var copiedFeedback by remember { mutableStateOf(false) }
    var showAppSettingsSheet by remember { mutableStateOf(false) }

    LaunchedEffect(copiedFeedback) {
        if (copiedFeedback) {
            delay(2_000L)
            copiedFeedback = false
        }
    }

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
            .verticalScroll(rememberScrollState()),
    ) {
        // Edge-to-edge flat Twitch purple banner with overlapping 72dp ringed avatar
        Box(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(NitroColors.TwitchPurplePrimary)
                    .statusBarsPadding()
                    .height(96.dp),
            )

            IconButton(
                onClick = { showAppSettingsSheet = true },
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(start = 10.dp, top = 6.dp)
                    .size(44.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color(0x40000000)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Settings,
                        contentDescription = "App Settings",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Box(
                modifier = Modifier
                    .padding(start = 16.dp)
                    .statusBarsPadding()
                    .padding(top = 56.dp)
                    .size(80.dp)
                    .clip(CircleShape)
                    .background(NitroColors.Background),
                contentAlignment = Alignment.Center,
            ) {
                if (creds != null) {
                    ChannelAvatar(
                        displayName = creds.displayName,
                        avatarUrl = "",
                        size = 72.dp,
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(NitroColors.SurfaceElevated),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Bolt,
                            contentDescription = "Twitch NITRO",
                            tint = NitroColors.TwitchPurpleActive,
                            modifier = Modifier.size(34.dp),
                        )
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            if (creds != null) {
                Text(
                    text = creds.displayName,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                    color = NitroColors.TextPrimary,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "@${creds.login}",
                    fontSize = 14.sp,
                    color = NitroColors.TextSecondary,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Signed in • Tokens encrypted on device",
                    fontSize = 12.5.sp,
                    color = NitroColors.TextMuted,
                )

                Spacer(modifier = Modifier.height(20.dp))

                Button(
                    onClick = onSignOut,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NitroColors.ChipSurface,
                        contentColor = NitroColors.ErrorText,
                    ),
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                ) {
                    Text("Sign out", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
            } else {
                Text(
                    text = "Sign in to Twitch NITRO",
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                    color = NitroColors.TextPrimary,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Sync your Following list and chat with communities.",
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = NitroColors.TextSecondary,
                )

                Spacer(modifier = Modifier.height(20.dp))

                Button(
                    onClick = {
                        if (!hasDefaultClientId && loginFlow.clientIdInput.isBlank()) {
                            developerExpanded = true
                        }
                        onStartPkceSignIn()
                    },
                    enabled = !loginFlow.isLoading,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NitroColors.TwitchPurplePrimary,
                        contentColor = Color.White,
                        disabledContainerColor = NitroColors.ChipSurface,
                        disabledContentColor = NitroColors.TextMuted,
                    ),
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) {
                    Text(
                        text = if (loginFlow.isLoading) "Authorizing..." else "Continue with Twitch",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                if (loginFlow.statusText != null && loginFlow.errorText == null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = loginFlow.statusText,
                        style = MaterialTheme.typography.bodySmall,
                        color = NitroColors.TextSecondary,
                    )
                }

                if (hasDefaultClientId && loginFlow.errorText != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = loginFlow.errorText,
                        style = MaterialTheme.typography.bodySmall,
                        color = NitroColors.ErrorText,
                    )
                }
            }

            if (!hasDefaultClientId) {
                Spacer(modifier = Modifier.height(24.dp))

                // Collapsible Developer / Custom Client ID section (only shown when no default Client ID is bundled)
                Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(NitroColors.Surface)
                    .border(0.5.dp, NitroColors.Hairline, RoundedCornerShape(12.dp)),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { developerExpanded = !developerExpanded }
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Developer / Custom Client ID",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = NitroColors.TextPrimary,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        val saved = loginFlow.clientIdInput.isNotBlank()
                        Text(
                            text = if (saved) "Client ID saved" else "OAuth PKCE configuration",
                            fontSize = 12.sp,
                            color = if (saved) NitroColors.TwitchPurpleActive else NitroColors.TextSecondary,
                        )
                    }
                    Icon(
                        imageVector = if (developerExpanded) {
                            Icons.Rounded.KeyboardArrowUp
                        } else {
                            Icons.Rounded.KeyboardArrowDown
                        },
                        contentDescription = if (developerExpanded) "Collapse developer settings" else "Expand developer settings",
                        tint = NitroColors.TextSecondary,
                    )
                }

                AnimatedVisibility(visible = developerExpanded) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 14.dp, bottom = 16.dp),
                    ) {
                        HorizontalDivider(thickness = 0.5.dp, color = NitroColors.Hairline)
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Uses OAuth 2.0 PKCE (Public client, no client secret). Register this Redirect URI in Twitch Developer Console:",
                            style = MaterialTheme.typography.bodySmall,
                            color = NitroColors.TextSecondary,
                        )
                        Spacer(modifier = Modifier.height(10.dp))

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(NitroColors.Background)
                                .border(0.5.dp, NitroColors.Hairline, RoundedCornerShape(8.dp))
                                .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = "Redirect URI",
                                    fontSize = 11.sp,
                                    color = NitroColors.TextSecondary,
                                )
                                Text(
                                    text = NitroRepository.OAUTH_REDIRECT_URI,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    color = NitroColors.TextPrimary,
                                )
                            }
                            if (copiedFeedback) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.padding(horizontal = 8.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = "Copied",
                                        tint = NitroColors.TwitchPurpleActive,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = "Copied",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = NitroColors.TwitchPurpleActive,
                                    )
                                }
                            } else {
                                IconButton(
                                    onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        cm?.setPrimaryClip(
                                            ClipData.newPlainText(
                                                "Twitch Redirect URI",
                                                NitroRepository.OAUTH_REDIRECT_URI,
                                            ),
                                        )
                                        copiedFeedback = true
                                    },
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ContentCopy,
                                        contentDescription = "Copy Redirect URI",
                                        tint = NitroColors.TextSecondary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        OutlinedTextField(
                            value = loginFlow.clientIdInput,
                            onValueChange = onClientIdChange,
                            label = { Text("Twitch Client ID") },
                            isError = loginFlow.errorText != null,
                            singleLine = true,
                            shape = RoundedCornerShape(8.dp),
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

                        if (loginFlow.errorText != null) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = loginFlow.errorText,
                                style = MaterialTheme.typography.bodySmall,
                                color = NitroColors.ErrorText,
                            )
                        }
                    }
                }
            }
            }

            Spacer(modifier = Modifier.height(bottomContentPadding))
        }
    }

    if (showAppSettingsSheet) {
        AppSettingsBottomSheet(
            settings = appSettings,
            onSetAmoledBlack = onSetAmoledBlack,
            onSetStartTab = onSetStartTab,
            onSetDefaultWifiQuality = onSetDefaultWifiQuality,
            onSetDefaultCellularQuality = onSetDefaultCellularQuality,
            onSetLivePreviewMode = onSetLivePreviewMode,
            onDismiss = { showAppSettingsSheet = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppSettingsBottomSheet(
    settings: AppSettings,
    onSetAmoledBlack: (Boolean) -> Unit,
    onSetStartTab: (StartTab) -> Unit,
    onSetDefaultWifiQuality: (DefaultQualityPref) -> Unit,
    onSetDefaultCellularQuality: (DefaultQualityPref) -> Unit,
    onSetLivePreviewMode: (LivePreviewMode) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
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
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = "App Settings",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = NitroColors.TextPrimary,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
            )
            HorizontalDivider(thickness = 0.5.dp, color = NitroColors.Hairline)

            // Group 1: Appearance
            SettingsSectionLabel("Appearance")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSetAmoledBlack(!settings.amoledBlack) }
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "AMOLED Pure Black",
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = NitroColors.TextPrimary,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Use true #000000 background on OLED displays",
                        fontSize = 12.sp,
                        color = NitroColors.TextSecondary,
                    )
                }
                Switch(
                    checked = settings.amoledBlack,
                    onCheckedChange = onSetAmoledBlack,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = NitroColors.TwitchPurplePrimary,
                        uncheckedThumbColor = NitroColors.TextSecondary,
                        uncheckedTrackColor = NitroColors.ChipSurface,
                        uncheckedBorderColor = NitroColors.HairlineStrong,
                    ),
                )
            }

            HorizontalDivider(
                thickness = 0.5.dp,
                color = NitroColors.Hairline,
                modifier = Modifier.padding(vertical = 6.dp),
            )

            // Group 2: Navigation
            SettingsSectionLabel("Navigation")
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
            ) {
                Text(
                    text = "Start tab",
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = NitroColors.TextPrimary,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Default landing screen on app launch",
                    fontSize = 12.sp,
                    color = NitroColors.TextSecondary,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    StartTab.entries.forEach { tab ->
                        SettingsOptionChip(
                            label = tab.label,
                            selected = settings.startTab == tab,
                            onClick = { onSetStartTab(tab) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            HorizontalDivider(
                thickness = 0.5.dp,
                color = NitroColors.Hairline,
                modifier = Modifier.padding(vertical = 6.dp),
            )

            // Group 3: Playback
            SettingsSectionLabel("Playback")
            LivePreviewPreferenceGrid(
                selected = settings.livePreviewMode,
                onSelect = onSetLivePreviewMode,
            )
            Spacer(modifier = Modifier.height(6.dp))
            QualityPreferenceGrid(
                title = "Default quality on Wi-Fi",
                selected = settings.defaultWifiQuality,
                onSelect = onSetDefaultWifiQuality,
            )
            Spacer(modifier = Modifier.height(6.dp))
            QualityPreferenceGrid(
                title = "Default quality on Cellular",
                selected = settings.defaultCellularQuality,
                onSelect = onSetDefaultCellularQuality,
            )
        }
    }
}

@Composable
private fun SettingsSectionLabel(title: String) {
    Text(
        text = title,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        color = NitroColors.TwitchPurpleActive,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 4.dp),
    )
}

@Composable
private fun LivePreviewPreferenceGrid(
    selected: LivePreviewMode,
    onSelect: (LivePreviewMode) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        Text(
            text = "Live Preview",
            fontSize = 14.5.sp,
            fontWeight = FontWeight.Medium,
            color = NitroColors.TextPrimary,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = "Muted inline preview in stream feeds",
            fontSize = 12.sp,
            color = NitroColors.TextSecondary,
        )
        Spacer(modifier = Modifier.height(10.dp))
        val rows = LivePreviewMode.entries.chunked(2)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            rows.forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    rowItems.forEach { mode ->
                        SettingsOptionChip(
                            label = mode.label,
                            selected = selected == mode,
                            onClick = { onSelect(mode) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QualityPreferenceGrid(
    title: String,
    selected: DefaultQualityPref,
    onSelect: (DefaultQualityPref) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        Text(
            text = title,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.Medium,
            color = NitroColors.TextPrimary,
        )
        Spacer(modifier = Modifier.height(10.dp))
        val rows = DefaultQualityPref.entries.chunked(3)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            rows.forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    rowItems.forEach { pref ->
                        SettingsOptionChip(
                            label = pref.label,
                            selected = selected == pref,
                            onClick = { onSelect(pref) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsOptionChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .height(36.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) NitroColors.TwitchPurplePrimary else NitroColors.ChipSurface)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) Color.White else NitroColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}
