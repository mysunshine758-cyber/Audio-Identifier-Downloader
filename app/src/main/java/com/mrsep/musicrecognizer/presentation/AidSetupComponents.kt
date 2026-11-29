package com.mrsep.musicrecognizer.presentation

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mrsep.musicrecognizer.R

internal object AidSetupPalette {
    val Screen1Bg = Color(0xFFFBFDFE)
    val Screen2Bg = Color(0xFFFFFFFF)
    val WaveSky = Color(0xFFCEE9FC)
    val WaveSkySoft = Color(0xFFE1F3FD)
    val BadgeBg = Color(0xFFE3F2FD)
    val BadgeBar = Color(0xFF0277BD)
    val Heading = Color(0xFF0F172A)
    val Body = Color(0xFF475569)
    val BodyDark = Color(0xFF334155)
    val CardBg = Color(0xFFFFFFFF)
    val CardBorder = Color(0xFFEDF1F5)
    val IconContainerBg = Color(0xFFE1F3FE)
    val IconStroke = Color(0xFF0277BD)
    val StatusPending = Color(0xFF1E293B)
    val StatusGranted = Color(0xFF00689C)
    val AllowButtonBg = Color(0xFFE5F3FD)
    val AllowButtonText = Color(0xFF00689C)
    val FolderActionText = Color(0xFF006087)
    val BackLinkText = Color(0xFF006699)
    val SwitchOffTrack = Color(0xFFCFD8DC)
    val SwitchOnTrack = Color(0xFF005F86)
    val PrimaryCtaScreen1 = Color(0xFF005B7F)
    val PrimaryCtaScreen2 = Color(0xFF00618A)
    val FeatureCardBg = Color(0xFFEDF6FF)
    val IllustrationDisc = Color(0xFFEDF6FF)
    val PhoneFrameBorder = Color(0xFF334155)
    val PhoneGlow = Color(0xFF006EB4)
    val QsTileActiveBg = Color(0xFFEAF4FE)
    val QsTileInactiveBg = Color(0xFFF8FAFC)
    val QsTileInactiveBorder = Color(0xFFF1F5F9)
    val QsTileActiveTint = Color(0xFF0284C7)
    val QsTileMutedTint = Color(0xFF94A3B8)
    val AidTileBorder = Color(0xFFE0F2FE)
    val AidTileIconTint = Color(0xFF006699)
    val AidTileLabel = Color(0xFF1E293B)
    val SparkleBlue = Color(0xFF0084C7)
    val ErrorText = Color(0xFFB91C1C)
    val Screen1PrimaryText = Color(0xFF171717)
    val Screen1SecondaryText = Color(0xFF525252)
    val Screen1StatusPending = Color(0xFF262626)
}

internal val PlusJakartaSansFontFamily = FontFamily(
    Font(R.font.plus_jakarta_sans_regular, FontWeight.Normal),
    Font(R.font.plus_jakarta_sans_medium, FontWeight.Medium),
    Font(R.font.plus_jakarta_sans_semibold, FontWeight.SemiBold),
    Font(R.font.plus_jakarta_sans_bold, FontWeight.Bold),
)

/** Draws the top-right radial sky wash from the exported Stitch onboarding screens. */
@Composable
internal fun AidSetupCanvasBackground(
    baseColor: Color,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(baseColor)
            .drawWithContent {
                val radius = size.width * 0.92f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            AidSetupPalette.WaveSky.copy(alpha = 0.52f),
                            AidSetupPalette.WaveSkySoft.copy(alpha = 0.24f),
                            Color.Transparent,
                        ),
                        center = Offset(size.width, 0f),
                        radius = radius,
                    ),
                    center = Offset(size.width, 0f),
                    radius = radius,
                )
                drawContent()
            },
        content = content,
    )
}

@Composable
internal fun AidWaveformBadge(
    barHeights: List<Dp>,
    badgeSize: Dp,
    barColor: Color = AidSetupPalette.BadgeBar,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.size(badgeSize),
        shape = RoundedCornerShape(16.dp),
        color = AidSetupPalette.BadgeBg,
        shadowElevation = 1.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(3.5.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            barHeights.forEach { height ->
                Box(
                    modifier = Modifier
                        .width(3.5.dp)
                        .height(height)
                        .clip(CircleShape)
                        .background(barColor),
                )
            }
        }
    }
}

@Composable
internal fun AidSectionHeading(
    title: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = title,
        fontSize = 15.sp,
        fontWeight = FontWeight.SemiBold,
        color = AidSetupPalette.Body,
        modifier = modifier.padding(start = 2.dp),
    )
}

@Composable
internal fun AidOnboardingCard(
    icon: @Composable () -> Unit,
    title: String,
    description: String,
    statusText: String? = null,
    isGranted: Boolean = false,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = AidSetupPalette.CardBg,
        border = BorderStroke(1.dp, AidSetupPalette.CardBorder),
        shadowElevation = 1.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .size(46.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(AidSetupPalette.IconContainerBg),
                    contentAlignment = Alignment.Center,
                ) {
                    icon()
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = AidSetupPalette.Heading,
                        lineHeight = 20.sp,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = description,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Normal,
                        color = AidSetupPalette.Body,
                        lineHeight = 18.sp,
                    )
                    if (statusText != null) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = statusText,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isGranted) {
                                AidSetupPalette.StatusGranted
                            } else {
                                AidSetupPalette.StatusPending
                            },
                            lineHeight = 18.sp,
                        )
                    }
                }
            }
            trailing()
        }
    }
}

@Composable
internal fun AidAllowPillButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick),
        shape = CircleShape,
        color = AidSetupPalette.AllowButtonBg,
    ) {
        Text(
            text = "Allow",
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = AidSetupPalette.AllowButtonText,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 9.dp),
        )
    }
}

@Composable
internal fun AidStitchSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(CircleShape)
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            ),
    ) {
        AidStitchSwitchVisual(checked = checked)
    }
}

@Composable
private fun AidStitchSwitchVisual(
    checked: Boolean,
    modifier: Modifier = Modifier,
) {
    val trackColor by animateColorAsState(
        targetValue = if (checked) AidSetupPalette.SwitchOnTrack else AidSetupPalette.SwitchOffTrack,
        animationSpec = tween(durationMillis = 180),
        label = "aidSwitchTrack",
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 22.dp else 0.dp,
        animationSpec = tween(durationMillis = 180),
        label = "aidSwitchThumb",
    )
    Box(
        modifier = modifier
            .size(width = 52.dp, height = 30.dp)
            .clip(CircleShape)
            .background(trackColor)
            .padding(4.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(22.dp)
                .shadow(elevation = 2.dp, shape = CircleShape)
                .clip(CircleShape)
                .background(Color.White),
        )
    }
}

@Composable
internal fun AidCompactSectionHeading(
    title: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = title,
        fontFamily = PlusJakartaSansFontFamily,
        fontSize = 15.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 22.sp,
        color = AidSetupPalette.Screen1SecondaryText,
        modifier = modifier.padding(start = 2.dp),
    )
}

@Composable
private fun AidCompactCardSurface(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = AidSetupPalette.CardBg,
        border = BorderStroke(1.dp, AidSetupPalette.CardBorder),
        shadowElevation = 1.dp,
        content = { Column(modifier = Modifier.fillMaxWidth(), content = content) },
    )
}

@Composable
private fun AidCompactIconBox(
    icon: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .padding(top = 2.dp)
            .size(46.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(AidSetupPalette.IconContainerBg),
        contentAlignment = Alignment.Center,
    ) {
        icon()
    }
}

@Composable
private fun AidCompactCardHeader(
    title: String,
    description: String,
) {
    Text(
        text = title,
        fontFamily = PlusJakartaSansFontFamily,
        fontSize = 16.sp,
        fontWeight = FontWeight.Bold,
        color = AidSetupPalette.Screen1PrimaryText,
        lineHeight = 20.sp,
    )
    Spacer(Modifier.height(1.dp))
    Text(
        text = description,
        fontFamily = PlusJakartaSansFontFamily,
        fontSize = 13.sp,
        fontWeight = FontWeight.Normal,
        color = AidSetupPalette.Screen1SecondaryText,
        lineHeight = 17.88.sp,
    )
}

@Composable
internal fun AidCompactPermissionCard(
    icon: @Composable () -> Unit,
    title: String,
    description: String,
    statusText: String,
    isGranted: Boolean,
    onAllowClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AidCompactCardSurface(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = 13.dp,
                    top = 12.dp,
                    end = 13.dp,
                    bottom = if (!isGranted) 8.dp else 12.dp,
                ),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
            ) {
                AidCompactIconBox(icon = icon)
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    AidCompactCardHeader(title = title, description = description)
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = statusText,
                        fontFamily = PlusJakartaSansFontFamily,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isGranted) {
                            AidSetupPalette.StatusGranted
                        } else {
                            AidSetupPalette.Screen1StatusPending
                        },
                        lineHeight = 19.sp,
                    )
                }
            }
            if (!isGranted) {
                Spacer(Modifier.height(6.dp))
                val interactionSource = remember { MutableInteractionSource() }
                // Outer 44dp hit box provides a full accessible touch target without inflating visual padding.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            role = Role.Button,
                            onClick = onAllowClick,
                        )
                        .padding(vertical = 3.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(CircleShape)
                            .indication(
                                interactionSource = interactionSource,
                                indication = ripple(),
                            ),
                        shape = CircleShape,
                        color = AidSetupPalette.AllowButtonBg,
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Allow",
                                fontFamily = PlusJakartaSansFontFamily,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = AidSetupPalette.AllowButtonText,
                                lineHeight = 20.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun AidCompactSwitchCard(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    AidCompactCardSurface(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 13.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp),
            ) {
                AidCompactCardHeader(title = title, description = description)
            }
            Box(
                modifier = Modifier
                    .sizeIn(minWidth = 52.dp, minHeight = 48.dp)
                    .clip(CircleShape)
                    .toggleable(
                        value = checked,
                        interactionSource = interactionSource,
                        indication = null,
                        role = Role.Switch,
                        onValueChange = onCheckedChange,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                AidStitchSwitchVisual(checked = checked)
            }
        }
    }
}

@Composable
internal fun AidCompactFolderCard(
    icon: @Composable () -> Unit,
    title: String,
    description: String,
    selectedFolderName: String?,
    onSelectFolder: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AidCompactCardSurface(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 13.dp, top = 12.dp, end = 13.dp, bottom = 4.dp),
            verticalAlignment = Alignment.Top,
        ) {
            AidCompactIconBox(icon = icon)
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                AidCompactCardHeader(title = title, description = description)
                if (selectedFolderName != null) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = selectedFolderName,
                        fontFamily = PlusJakartaSansFontFamily,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = AidSetupPalette.StatusGranted,
                        lineHeight = 19.sp,
                    )
                }
                Box(
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button, onClick = onSelectFolder)
                        .padding(vertical = 8.dp)
                        .padding(end = 12.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        text = "Select folder",
                        fontFamily = PlusJakartaSansFontFamily,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = AidSetupPalette.FolderActionText,
                        lineHeight = 21.sp,
                    )
                }
            }
        }
    }
}

@Composable
internal fun AidPrimaryPillButton(
    text: String,
    containerColor: Color,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
    fontFamily: FontFamily? = null,
    fontWeight: FontWeight = FontWeight.SemiBold,
    minHeight: Dp = 54.dp,
    letterSpacing: TextUnit = 0.2.sp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = minHeight),
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = Color.White,
            disabledContainerColor = containerColor.copy(alpha = 0.55f),
            disabledContentColor = Color.White.copy(alpha = 0.85f),
        ),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 1.dp, pressedElevation = 0.dp),
    ) {
        if (leadingIcon != null) {
            leadingIcon()
            Spacer(Modifier.width(10.dp))
        }
        Text(
            text = text,
            fontFamily = fontFamily,
            fontSize = 16.sp,
            fontWeight = fontWeight,
            letterSpacing = letterSpacing,
        )
    }
}

/**
 * Recreates the Quick Settings phone illustration from Stitch screen_2 with the
 * highlighted AID shortcut popping out of the top-right slot with sparkle rays.
 */
@Composable
internal fun QuickSettingsPhoneIllustration(
    tileLabel: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 336.dp)
                .fillMaxWidth()
                .height(248.dp),
        ) {
            // Soft pastel circular backdrop behind the phone frame.
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .size(width = 304.dp, height = 244.dp)
                    .clip(CircleShape)
                    .background(AidSetupPalette.IllustrationDisc),
            )

            // Phone top-half mockup frame (open bezel at bottom matching border-b-0).
            val bezelShape = RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .widthIn(max = 276.dp)
                    .fillMaxWidth(0.84f)
                    .height(222.dp)
                    .shadow(
                        elevation = 14.dp,
                        shape = bezelShape,
                        ambientColor = AidSetupPalette.PhoneGlow.copy(alpha = 0.22f),
                        spotColor = AidSetupPalette.PhoneGlow.copy(alpha = 0.22f),
                    )
                    .clip(bezelShape)
                    .background(Color.White)
                    .drawWithContent {
                        drawContent()
                        drawOpenBottomPhoneBezel(
                            strokeColor = AidSetupPalette.PhoneFrameBorder,
                            strokeWidthPx = 5.dp.toPx(),
                            cornerRadiusPx = 36.dp.toPx(),
                        )
                    },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // Punch-hole camera.
                    Box(
                        modifier = Modifier
                            .size(13.dp)
                            .clip(CircleShape)
                            .background(AidSetupPalette.Heading),
                    )
                    Spacer(Modifier.height(4.dp))
                    // Mini mockup status bar ("9:41" + connectivity glyphs).
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 22.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "9:41",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = AidSetupPalette.BodyDark,
                        )
                        Row(
                            modifier = Modifier.alpha(0.7f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            StitchWifiSolidMiniIcon(
                                color = AidSetupPalette.BodyDark,
                                modifier = Modifier.size(11.dp),
                            )
                            Box(
                                modifier = Modifier
                                    .size(width = 9.dp, height = 11.dp)
                                    .border(1.dp, AidSetupPalette.BodyDark, RoundedCornerShape(2.dp))
                                    .padding(1.5.dp),
                                contentAlignment = Alignment.BottomCenter,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .background(AidSetupPalette.BodyDark),
                                )
                            }
                        }
                    }

                    // 2x3 Quick Settings tile grid (top-right slot intentionally open for AID pop-out).
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            MockupTile(
                                background = AidSetupPalette.QsTileActiveBg,
                                borderColor = null,
                                modifier = Modifier.weight(1f),
                            ) {
                                StitchWifiTileIcon(
                                    color = AidSetupPalette.QsTileActiveTint,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            MockupTile(
                                background = AidSetupPalette.QsTileInactiveBg,
                                borderColor = AidSetupPalette.QsTileInactiveBorder,
                                modifier = Modifier.weight(1f),
                            ) {
                                StitchBluetoothTileIcon(
                                    color = AidSetupPalette.QsTileActiveTint,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            Spacer(modifier = Modifier.weight(1f).height(46.dp))
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            MockupTile(
                                background = AidSetupPalette.QsTileInactiveBg,
                                borderColor = AidSetupPalette.QsTileInactiveBorder,
                                modifier = Modifier.weight(1f),
                            ) {
                                StitchFlashlightTileIcon(
                                    color = AidSetupPalette.QsTileMutedTint,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            MockupTile(
                                background = AidSetupPalette.QsTileInactiveBg,
                                borderColor = AidSetupPalette.QsTileInactiveBorder,
                                modifier = Modifier.weight(1f),
                            ) {
                                StitchAutoRotateTileIcon(
                                    color = AidSetupPalette.QsTileMutedTint,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            MockupTile(
                                background = AidSetupPalette.QsTileInactiveBg,
                                borderColor = AidSetupPalette.QsTileInactiveBorder,
                                modifier = Modifier.weight(1f),
                            ) {
                                StitchAirplaneTileIcon(
                                    color = AidSetupPalette.QsTileMutedTint,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }

                // Bottom soft fade mask into white screen background.
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(40.dp)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.White),
                            ),
                        ),
                )
            }

            // Pop-out highlighted AID Quick Settings tile + sparkle rays (top-right).
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 24.dp, end = 4.dp),
            ) {
                Canvas(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(width = 48.dp, height = 34.dp)
                        .offset(x = 4.dp, y = (-14).dp),
                ) {
                    drawSparkleRay(color = AidSetupPalette.SparkleBlue, angleDeg = 28f, offset = Offset(10.dp.toPx(), 10.dp.toPx()), rayLength = 13.dp.toPx())
                    drawSparkleRay(color = AidSetupPalette.SparkleBlue, angleDeg = 48f, offset = Offset(23.dp.toPx(), 14.dp.toPx()), rayLength = 13.dp.toPx())
                    drawSparkleRay(color = AidSetupPalette.SparkleBlue, angleDeg = 70f, offset = Offset(30.dp.toPx(), 24.dp.toPx()), rayLength = 12.dp.toPx())
                }
                Surface(
                    modifier = Modifier
                        .padding(top = 16.dp, end = 10.dp)
                        .size(width = 102.dp, height = 52.dp)
                        .shadow(
                            elevation = 12.dp,
                            shape = RoundedCornerShape(16.dp),
                            ambientColor = AidSetupPalette.SparkleBlue.copy(alpha = 0.28f),
                            spotColor = AidSetupPalette.SparkleBlue.copy(alpha = 0.28f),
                        ),
                    shape = RoundedCornerShape(16.dp),
                    color = Color.White,
                    border = BorderStroke(1.dp, AidSetupPalette.AidTileBorder),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StitchMicrophoneIcon(
                            color = AidSetupPalette.AidTileIconTint,
                            strokeWidthDp = 2.2.dp,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = tileLabel,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AidSetupPalette.AidTileLabel,
                            letterSpacing = 0.4.sp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MockupTile(
    background: Color,
    borderColor: Color?,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .height(46.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(background)
            .then(
                if (borderColor != null) {
                    Modifier.border(1.dp, borderColor, RoundedCornerShape(16.dp))
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

@Composable
internal fun QuickAccessInfoCard(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = AidSetupPalette.FeatureCardBg,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Surface(
                modifier = Modifier.size(44.dp),
                shape = CircleShape,
                color = Color.White,
                shadowElevation = 1.dp,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    StitchBoltIcon(
                        color = AidSetupPalette.QsTileActiveTint,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Quick & easy access",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = AidSetupPalette.Heading,
                    lineHeight = 21.sp,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Add an AID tile to your Quick Settings to identify music anytime.",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Normal,
                    color = AidSetupPalette.BodyDark,
                    lineHeight = 19.sp,
                )
            }
        }
    }
}

private fun DrawScope.drawOpenBottomPhoneBezel(
    strokeColor: Color,
    strokeWidthPx: Float,
    cornerRadiusPx: Float,
) {
    val half = strokeWidthPx / 2f
    val arcDiameter = cornerRadiusPx * 2f
    val path = Path().apply {
        moveTo(half, size.height)
        lineTo(half, half + cornerRadiusPx)
        arcTo(
            rect = Rect(half, half, half + arcDiameter, half + arcDiameter),
            startAngleDegrees = 180f,
            sweepAngleDegrees = 90f,
            forceMoveTo = false,
        )
        lineTo(size.width - half - cornerRadiusPx, half)
        arcTo(
            rect = Rect(size.width - half - arcDiameter, half, size.width - half, half + arcDiameter),
            startAngleDegrees = 270f,
            sweepAngleDegrees = 90f,
            forceMoveTo = false,
        )
        lineTo(size.width - half, size.height)
    }
    drawPath(
        path = path,
        color = strokeColor,
        style = Stroke(width = strokeWidthPx, cap = StrokeCap.Butt, join = StrokeJoin.Round),
    )
}

private fun DrawScope.drawSparkleRay(
    color: Color,
    angleDeg: Float,
    offset: Offset,
    rayLength: Float,
) {
    val rayWidth = 5.5.dp.toPx()
    rotate(degrees = angleDeg, pivot = offset) {
        drawRoundRect(
            color = color,
            topLeft = Offset(offset.x - rayWidth / 2f, offset.y - rayLength / 2f),
            size = Size(rayWidth, rayLength),
            cornerRadius = CornerRadius(rayWidth / 2f, rayWidth / 2f),
        )
    }
}

// --- Stitch SVG-faithful vector icons drawn in Compose Canvas (24x24 normalized grid) ---

@Composable
internal fun StitchMicrophoneIcon(
    color: Color = AidSetupPalette.IconStroke,
    strokeWidthDp: Dp = 1.8.dp,
    modifier: Modifier = Modifier.size(24.dp),
) {
    Canvas(modifier = modifier) {
        val u = size.minDimension / 24f
        val stroke = Stroke(width = strokeWidthDp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawRoundRect(
            color = color,
            topLeft = Offset(9f * u, 2f * u),
            size = Size(6f * u, 11f * u),
            cornerRadius = CornerRadius(3f * u, 3f * u),
            style = stroke,
        )
        val arc = Path().apply {
            moveTo(5f * u, 10f * u)
            arcTo(
                rect = Rect(5f * u, 3f * u, 19f * u, 17f * u),
                startAngleDegrees = 180f,
                sweepAngleDegrees = -180f,
                forceMoveTo = true,
            )
        }
        drawPath(arc, color = color, style = stroke)
        drawLine(color, Offset(12f * u, 17f * u), Offset(12f * u, 21f * u), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(color, Offset(8.5f * u, 21f * u), Offset(15.5f * u, 21f * u), strokeWidth = stroke.width, cap = StrokeCap.Round)
    }
}

@Composable
internal fun StitchBellIcon(
    color: Color = AidSetupPalette.IconStroke,
    modifier: Modifier = Modifier.size(24.dp),
) {
    Canvas(modifier = modifier) {
        val u = size.minDimension / 24f
        val stroke = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val bell = Path().apply {
            moveTo(15f * u, 17f * u)
            lineTo(20f * u, 17f * u)
            lineTo(18.595f * u, 15.595f * u)
            cubicTo(18.214f * u, 15.214f * u, 18f * u, 14.697f * u, 18f * u, 14.158f * u)
            lineTo(18f * u, 11f * u)
            cubicTo(18f * u, 8.03f * u, 16.0f * u, 5.5f * u, 13.5f * u, 4.9f * u)
            lineTo(13.5f * u, 4.2f * u)
            arcTo(Rect(10.5f * u, 2.7f * u, 13.5f * u, 5.7f * u), 0f, -180f, false)
            lineTo(10.5f * u, 4.9f * u)
            cubicTo(8.0f * u, 5.5f * u, 6f * u, 8.03f * u, 6f * u, 11f * u)
            lineTo(6f * u, 14.159f * u)
            cubicTo(6f * u, 14.697f * u, 5.786f * u, 15.214f * u, 5.405f * u, 15.595f * u)
            lineTo(4f * u, 17f * u)
            lineTo(15f * u, 17f * u)
        }
        drawPath(bell, color = color, style = stroke)
        drawArc(
            color = color,
            startAngle = 0f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(9f * u, 14f * u),
            size = Size(6f * u, 6f * u),
            style = stroke,
        )
    }
}

@Composable
internal fun StitchBubbleLayersIcon(
    color: Color = AidSetupPalette.IconStroke,
    modifier: Modifier = Modifier.size(24.dp),
) {
    Canvas(modifier = modifier) {
        val u = size.minDimension / 24f
        val stroke = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawRoundRect(
            color = color,
            topLeft = Offset(7f * u, 7f * u),
            size = Size(12f * u, 12f * u),
            cornerRadius = CornerRadius(3f * u, 3f * u),
            style = stroke,
        )
        val backSquare = Path().apply {
            moveTo(5f * u, 15f * u)
            lineTo(4f * u, 15f * u)
            quadraticTo(2f * u, 15f * u, 2f * u, 13f * u)
            lineTo(2f * u, 6f * u)
            quadraticTo(2f * u, 4f * u, 4f * u, 4f * u)
            lineTo(11f * u, 4f * u)
            quadraticTo(13f * u, 4f * u, 13f * u, 6f * u)
            lineTo(13f * u, 7f * u)
        }
        drawPath(backSquare, color = color, style = stroke)
    }
}

@Composable
internal fun StitchFolderIcon(
    color: Color = AidSetupPalette.IconStroke,
    modifier: Modifier = Modifier.size(24.dp),
) {
    Canvas(modifier = modifier) {
        val u = size.minDimension / 24f
        val stroke = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val folder = Path().apply {
            moveTo(3f * u, 7f * u)
            lineTo(3f * u, 17f * u)
            quadraticTo(3f * u, 19f * u, 5f * u, 19f * u)
            lineTo(19f * u, 19f * u)
            quadraticTo(21f * u, 19f * u, 21f * u, 17f * u)
            lineTo(21f * u, 9f * u)
            quadraticTo(21f * u, 7f * u, 19f * u, 7f * u)
            lineTo(13f * u, 7f * u)
            lineTo(11f * u, 5f * u)
            lineTo(5f * u, 5f * u)
            quadraticTo(3f * u, 5f * u, 3f * u, 7f * u)
            close()
        }
        drawPath(folder, color = color, style = stroke)
    }
}

@Composable
internal fun StitchPlusSquareIcon(
    color: Color = Color.White,
    modifier: Modifier = Modifier.size(22.dp),
) {
    Canvas(modifier = modifier) {
        val u = size.minDimension / 24f
        val stroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawRoundRect(
            color = color,
            topLeft = Offset(3f * u, 3f * u),
            size = Size(18f * u, 18f * u),
            cornerRadius = CornerRadius(5f * u, 5f * u),
            style = stroke,
        )
        drawLine(color, Offset(12f * u, 8f * u), Offset(12f * u, 16f * u), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(color, Offset(8f * u, 12f * u), Offset(16f * u, 12f * u), strokeWidth = stroke.width, cap = StrokeCap.Round)
    }
}

@Composable
private fun StitchWifiSolidMiniIcon(color: Color, modifier: Modifier) {
    Canvas(modifier = modifier) {
        val u = size.minDimension / 24f
        val p = Path().apply {
            moveTo(12f * u, 5f * u)
            cubicTo(7.3f * u, 5f * u, 3.1f * u, 6.9f * u, 0f, 10f * u)
            lineTo(12f * u, 21f * u)
            lineTo(24f * u, 10f * u)
            cubicTo(20.9f * u, 6.9f * u, 16.7f * u, 5f * u, 12f * u, 5f * u)
            close()
        }
        drawPath(p, color = color)
    }
}

@Composable
private fun StitchWifiTileIcon(color: Color, modifier: Modifier) {
    Canvas(modifier = modifier) {
        val u = size.minDimension / 24f
        val stroke = Stroke(width = 2.0.dp.toPx(), cap = StrokeCap.Round)
        drawArc(color, 225f, 90f, false, Offset(-1f * u, 6f * u), Size(26f * u, 26f * u), style = stroke)
        drawArc(color, 225f, 90f, false, Offset(3.5f * u, 10.5f * u), Size(17f * u, 17f * u), style = stroke)
        drawArc(color, 225f, 90f, false, Offset(8f * u, 15f * u), Size(8f * u, 8f * u), style = stroke)
        drawCircle(color, radius = 1.4f * u, center = Offset(12f * u, 19.5f * u))
    }
}

@Composable
private fun StitchBluetoothTileIcon(color: Color, modifier: Modifier) {
    Canvas(modifier = modifier) {
        val u = size.minDimension / 24f
        val stroke = Stroke(width = 2.0.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val p = Path().apply {
            moveTo(6.5f * u, 7f * u)
            lineTo(17.5f * u, 17f * u)
            lineTo(12f * u, 22f * u)
            lineTo(12f * u, 2f * u)
            lineTo(17.5f * u, 7f * u)
            lineTo(6.5f * u, 17f * u)
        }
        drawPath(p, color = color, style = stroke)
    }
}

@Composable
private fun StitchFlashlightTileIcon(color: Color, modifier: Modifier) {
    Canvas(modifier = modifier) {
        val u = size.minDimension / 24f
        val p = Path().apply {
            moveTo(6f * u, 2f * u)
            lineTo(18f * u, 2f * u)
            lineTo(18f * u, 5f * u)
            lineTo(14f * u, 9f * u)
            lineTo(14f * u, 20f * u)
            cubicTo(14f * u, 21.1f * u, 13.1f * u, 22f * u, 12f * u, 22f * u)
            cubicTo(10.9f * u, 22f * u, 10f * u, 21.1f * u, 10f * u, 20f * u)
            lineTo(10f * u, 9f * u)
            lineTo(6f * u, 5f * u)
            close()
        }
        drawPath(p, color = color)
    }
}

@Composable
private fun StitchAutoRotateTileIcon(color: Color, modifier: Modifier) {
    Canvas(modifier = modifier) {
        val u = size.minDimension / 24f
        val stroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawArc(
            color = color,
            startAngle = 35f,
            sweepAngle = 295f,
            useCenter = false,
            topLeft = Offset(3.5f * u, 3.5f * u),
            size = Size(17f * u, 17f * u),
            style = stroke,
        )
        val arrow = Path().apply {
            moveTo(20.5f * u, 4.5f * u)
            lineTo(20.5f * u, 9.5f * u)
            lineTo(15.5f * u, 9.5f * u)
        }
        drawPath(arrow, color = color, style = stroke)
    }
}

@Composable
private fun StitchAirplaneTileIcon(color: Color, modifier: Modifier) {
    Canvas(modifier = modifier) {
        val u = size.minDimension / 24f
        val p = Path().apply {
            moveTo(21f * u, 16f * u)
            lineTo(21f * u, 14f * u)
            lineTo(13f * u, 9f * u)
            lineTo(13f * u, 3.5f * u)
            cubicTo(13f * u, 2.67f * u, 12.33f * u, 2f * u, 11.5f * u, 2f * u)
            cubicTo(10.67f * u, 2f * u, 10f * u, 2.67f * u, 10f * u, 3.5f * u)
            lineTo(10f * u, 9f * u)
            lineTo(2f * u, 14f * u)
            lineTo(2f * u, 16f * u)
            lineTo(10f * u, 13.5f * u)
            lineTo(10f * u, 19f * u)
            lineTo(8f * u, 20.5f * u)
            lineTo(8f * u, 22f * u)
            lineTo(11.5f * u, 21f * u)
            lineTo(15f * u, 22f * u)
            lineTo(15f * u, 20.5f * u)
            lineTo(13f * u, 19f * u)
            lineTo(13f * u, 13.5f * u)
            close()
        }
        drawPath(p, color = color)
    }
}

@Composable
private fun StitchBoltIcon(color: Color, modifier: Modifier) {
    Canvas(modifier = modifier) {
        val u = size.minDimension / 24f
        val p = Path().apply {
            moveTo(13f * u, 2f * u)
            lineTo(3f * u, 14f * u)
            lineTo(10f * u, 14f * u)
            lineTo(10f * u, 22f * u)
            lineTo(20f * u, 10f * u)
            lineTo(13f * u, 10f * u)
            close()
        }
        drawPath(p, color = color)
    }
}
