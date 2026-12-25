package com.twitchnitro.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.twitchnitro.app.ui.theme.NitroColors
import com.twitchnitro.app.ui.theme.NitroMotion

val FloatingPillHeight = 60.dp
val FloatingPillHorizontalInset = 22.dp
val FloatingPillBottomMargin = 10.dp
val MiniPlayerFloatingGap = 8.dp
val MiniPlayerFloatingHorizontalInset = 16.dp

enum class MainNavTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    Home("Home", Icons.Rounded.Home, Icons.Outlined.Home),
    Browse("Browse", Icons.Rounded.Search, Icons.Outlined.Search),
    Profile("Profile", Icons.Rounded.Person, Icons.Outlined.Person),
}

/**
 * Floating translucent smoked-glass pill bottom navigation bar with a sliding spatial-spring
 * active capsule, specular hairline rim, and AMOLED-calibrated high-contrast tinting.
 * Only displays tabs whose screens are genuinely implemented.
 */
@Composable
fun NitroBottomNavBar(
    selectedTab: MainNavTab,
    onSelectTab: (MainNavTab) -> Unit,
    isInteractive: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val reduceMotion = NitroMotion.rememberReduceMotionEnabled()
    val density = LocalDensity.current
    val tabs = MainNavTab.entries
    val selectedIndex = tabs.indexOf(selectedTab).coerceAtLeast(0)
    val capsuleColor = NitroColors.TwitchPurpleActive.copy(
        alpha = if (NitroColors.isAmoled) 0.18f else 0.16f,
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(
                start = FloatingPillHorizontalInset,
                end = FloatingPillHorizontalInset,
                bottom = FloatingPillBottomMargin,
            ),
        contentAlignment = Alignment.Center,
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(FloatingPillHeight)
                .nitroGlassSurface(
                    shape = CircleShape,
                    isAmoled = NitroColors.isAmoled,
                    reduceMotion = reduceMotion,
                )
                .padding(horizontal = 6.dp, vertical = 5.dp),
        ) {
            val slotWidthDp = maxWidth / tabs.size
            val slotWidthPx = with(density) { slotWidthDp.toPx() }
            val capsuleX by animateFloatAsState(
                targetValue = selectedIndex * slotWidthPx,
                animationSpec = NitroMotion.fastSpatialSpec(reduceMotion),
                label = "floatingPillActiveCapsuleX",
            )

            // Sliding active pill indicator strictly in GPU graphicsLayer phase.
            Box(
                modifier = Modifier
                    .width(slotWidthDp)
                    .fillMaxHeight()
                    .graphicsLayer { translationX = capsuleX }
                    .clip(CircleShape)
                    .background(capsuleColor),
            )

            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tabs.forEach { tab ->
                    val selected = tab == selectedTab
                    val tint by animateColorAsState(
                        targetValue = if (selected) NitroColors.TwitchPurpleActive else NitroColors.TextPrimary,
                        animationSpec = NitroMotion.fastEffectsSpec(reduceMotion),
                        label = "navTabTint_${tab.name}",
                    )
                    val interaction = remember { MutableInteractionSource() }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .pressScale(interaction)
                            .clip(CircleShape)
                            .clickable(
                                enabled = isInteractive,
                                interactionSource = interaction,
                                indication = null,
                                onClick = { onSelectTab(tab) },
                            ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                            contentDescription = tab.label,
                            tint = tint,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = tab.label,
                            color = tint,
                            fontSize = 11.sp,
                            lineHeight = 13.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}
