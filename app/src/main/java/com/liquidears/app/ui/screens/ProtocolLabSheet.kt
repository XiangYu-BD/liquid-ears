package com.liquidears.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liquidears.app.core.model.EarbudBrand
import com.liquidears.app.core.model.EarbudState
import com.liquidears.app.core.model.ProtocolLogDirection
import com.liquidears.app.core.model.VivoWireProfile
import com.liquidears.app.ui.liquidglass.LiquidGlassCard
import com.liquidears.app.ui.liquidglass.LiquidGlassIconButton
import com.liquidears.app.ui.liquidglass.LiquidGlassPillButton
import com.liquidears.app.ui.theme.LiquidPalette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ProtocolLabOverlay(
    state: EarbudState,
    onDismiss: () -> Unit,
    onSelectVivoProfile: (VivoWireProfile) -> Unit,
    onSendRawHex: (String) -> Unit,
    onRefresh: () -> Unit,
    onClearLogs: () -> Unit
) {
    var hexInput by remember { mutableStateOf("") }
    val timeFormatter = remember { SimpleDateFormat("HH:mm:ss.SSS", Locale.US) }
    val brand = state.device?.profileType?.brand ?: EarbudBrand.VIVO

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x520F172A))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(14.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        LiquidGlassCard(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.86f)
                .clip(RoundedCornerShape(30.dp))
                .background(Color(0xFAFAFBFD))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                ),
            cornerRadius = 30.dp,
            tint = Color(0xF8FFFFFF),
            highlightStrength = 1.15f,
            elevation = 20.dp,
            contentPadding = PaddingValues(18.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "协议实验室",
                            color = LiquidPalette.TextPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "实时蓝牙指令帧监控与探测",
                            color = LiquidPalette.TextMuted,
                            fontSize = 11.sp
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LiquidGlassIconButton(
                            icon = Icons.Rounded.DeleteOutline,
                            contentDescription = "清空日志",
                            tint = LiquidPalette.TextSecondary,
                            onClick = onClearLogs
                        )
                        LiquidGlassIconButton(
                            icon = Icons.Rounded.Close,
                            contentDescription = "关闭实验室",
                            tint = LiquidPalette.TextSecondary,
                            onClick = onDismiss
                        )
                    }
                }

                if (brand == EarbudBrand.VIVO) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        VivoWireProfile.entries.forEach { profile ->
                            LiquidGlassPillButton(
                                text = profile.label,
                                selected = state.vivoWireProfile == profile,
                                accentColor = LiquidPalette.VivoCobalt,
                                onClick = { onSelectVivoProfile(profile) }
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LiquidGlassPillButton(
                        text = "全量刷新",
                        selected = false,
                        onClick = onRefresh
                    )
                    if (brand == EarbudBrand.VIVO) {
                        LiquidGlassPillButton(
                            text = "查电量 0x0207",
                            selected = false,
                            onClick = { onSendRawHex("FF 04 00 00 00 1B 02 07") }
                        )
                        LiquidGlassPillButton(
                            text = "查降噪 0x0230",
                            selected = false,
                            onClick = { onSendRawHex("FF 03 00 00 00 1B 02 30") }
                        )
                        LiquidGlassPillButton(
                            text = "查型号 0x021B",
                            selected = false,
                            onClick = { onSendRawHex("FF 03 00 00 00 1B 02 1B") }
                        )
                    } else {
                        LiquidGlassPillButton(
                            text = "查 L/R 电量 (10 01)",
                            selected = false,
                            onClick = { onSendRawHex("10 01") }
                        )
                        LiquidGlassPillButton(
                            text = "查盒电量 (10 02)",
                            selected = false,
                            onClick = { onSendRawHex("10 02") }
                        )
                        LiquidGlassPillButton(
                            text = "查 DSEE (E6 02)",
                            selected = false,
                            onClick = { onSendRawHex("E6 02") }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = hexInput,
                        onValueChange = { hexInput = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        placeholder = {
                            Text(
                                text = if (brand == EarbudBrand.VIVO) {
                                    "GAIA Hex，如 FF 03 00 03 00 1B 01 30 00 02 01"
                                } else {
                                    "Sony MDR payload，如 66 02（自动拦截 0x22）"
                                },
                                fontSize = 11.sp,
                                color = LiquidPalette.TextMuted
                            )
                        },
                        shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = LiquidPalette.TextPrimary,
                            unfocusedTextColor = LiquidPalette.TextPrimary,
                            focusedBorderColor = LiquidPalette.VivoCobalt,
                            unfocusedBorderColor = Color(0x280F172A)
                        )
                    )
                    LiquidGlassIconButton(
                        icon = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = "发送原始帧",
                        active = hexInput.isNotBlank(),
                        onClick = {
                            if (hexInput.isNotBlank()) {
                                onSendRawHex(hexInput)
                            }
                        }
                    )
                }

                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(Color(0x0D0F172A), RoundedCornerShape(18.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    reverseLayout = true
                ) {
                    items(state.protocolLogs.reversed()) { entry ->
                        val badgeColor = when (entry.direction) {
                            ProtocolLogDirection.TX -> LiquidPalette.VivoCobalt
                            ProtocolLogDirection.RX -> Color(0xFF15803D)
                            ProtocolLogDirection.INFO -> LiquidPalette.TextSecondary
                            ProtocolLogDirection.ERR -> LiquidPalette.BatteryRed
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0xD8FFFFFF), RoundedCornerShape(12.dp))
                                .padding(horizontal = 10.dp, vertical = 7.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "[${entry.direction.name}] ${entry.summary}",
                                    color = badgeColor,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = timeFormatter.format(Date(entry.timestampMs)),
                                    color = LiquidPalette.TextMuted,
                                    fontSize = 10.sp
                                )
                            }
                            if (entry.hex.isNotBlank()) {
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = entry.hex,
                                    color = LiquidPalette.TextPrimary.copy(alpha = 0.85f),
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
