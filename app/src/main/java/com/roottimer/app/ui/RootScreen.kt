package com.roottimer.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.roottimer.app.R
import com.roottimer.app.UpdateInfo
import com.roottimer.app.UpdateUiState

/**
 * Dark, monochrome control console for Galaxy S24 temporary root.
 *
 * Three top-level tabs:
 *   0. 控制   — root status, primary action, run options, quick actions
 *   1. 日志   — full-height live log viewer + export
 *   2. 关于   — credits, open-source notices, safety boundaries
 *
 * All callbacks and state remain owned by MainActivity; this file is layout
 * and interaction feedback only.
 */
@Composable
fun RootScreen(
    rootLabel: String,
    rootDetail: String,
    rootDot: Color,
    shizukuLabel: String,
    shizukuDot: Color,
    statusText: String,
    statusColor: Color,
    runLabel: String,
    runEnabled: Boolean,
    isRunning: Boolean,
    isSoftRebooting: Boolean,
    moduleMode: Boolean,
    autoSoftReboot: Boolean,
    ksuVersion: String,
    appVersion: String,
    updateState: UpdateUiState,
    targetLabel: String,
    logs: List<String>,
    onRun: () -> Unit,
    onModuleToggle: (Boolean) -> Unit,
    onAutoSoftRebootToggle: (Boolean) -> Unit,
    onKsuVersionChange: (String) -> Unit,
    onSoftRebootNow: () -> Unit,
    onFixKernelFeatures: () -> Unit,
    onExportLogs: () -> Unit,
    onClearLogs: () -> Unit,
    onOpenManager: () -> Unit,
    onOpenLsposed: () -> Unit,
    onOpenRepo: () -> Unit,
    onOpenManager325: () -> Unit,
    onOpenManager331: () -> Unit,
    onOpenManager332: () -> Unit,
    onCheckUpdate: () -> Unit,
    onOpenUpdate: () -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf(0) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(BgTop, BgBottom))),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            TopBar(targetLabel)

            Box(modifier = Modifier.weight(1f)) {
                when (tab) {
                    0 -> ControlPage(
                        rootLabel = rootLabel,
                        rootDetail = rootDetail,
                        rootDot = rootDot,
                        shizukuLabel = shizukuLabel,
                        shizukuDot = shizukuDot,
                        statusText = statusText,
                        statusColor = statusColor,
                        runLabel = runLabel,
                        runEnabled = runEnabled,
                        isRunning = isRunning,
                        isSoftRebooting = isSoftRebooting,
                        moduleMode = moduleMode,
                        autoSoftReboot = autoSoftReboot,
                        ksuVersion = ksuVersion,
                        targetLabel = targetLabel,
                        onRun = onRun,
                        onModuleToggle = onModuleToggle,
                        onAutoSoftRebootToggle = onAutoSoftRebootToggle,
                        onKsuVersionChange = onKsuVersionChange,
                        onSoftRebootNow = onSoftRebootNow,
                        onFixKernelFeatures = onFixKernelFeatures,
                        onExportLogs = onExportLogs,
                        onOpenManager = onOpenManager,
                        onOpenLsposed = onOpenLsposed,
                    )
                    1 -> LogPage(logs = logs, onExportLogs = onExportLogs, onClearLogs = onClearLogs)
                    else -> AboutPage(
                        appVersion = appVersion,
                        updateState = updateState,
                        onCheckUpdate = onCheckUpdate,
                        onOpenUpdate = onOpenUpdate,
                        onOpenRepo = onOpenRepo,
                        onOpenManager325 = onOpenManager325,
                        onOpenManager331 = onOpenManager331,
                        onOpenManager332 = onOpenManager332,
                    )
                }
            }

            BottomNav(
                selected = tab,
                logCount = logs.size,
                onSelect = { tab = it },
            )
        }
    }
}

/* ---------------------------------------------------------------- chrome */

@Composable
private fun TopBar(targetLabel: String) {
    val supported = targetLabel.isNotBlank() && targetLabel != "unsupported"
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(CardBg)
                .border(1.dp, BorderColor, RoundedCornerShape(11.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "S",
                color = Accent,
                fontSize = 16.sp,
                fontWeight = FontWeight.Black,
            )
        }
        Spacer(Modifier.width(11.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                "GALAXY S24 SERIES",
                fontSize = 9.sp,
                letterSpacing = 1.8.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextTertiary,
                maxLines = 1,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                stringResource(R.string.app_title),
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Surface(
            shape = RoundedCornerShape(11.dp),
            color = CardBg,
            border = BorderStroke(1.dp, BorderColor),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(if (supported) Accent else Danger),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    if (supported) targetLabel else "不支持",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (supported) TextPrimary else Danger,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun BottomNav(
    selected: Int,
    logCount: Int,
    onSelect: (Int) -> Unit,
) {
    Surface(
        color = NavBg,
        border = BorderStroke(1.dp, DividerColor),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            NavItem(
                selected = selected == 0,
                icon = Icons.Rounded.PlayArrow,
                label = "控制",
                modifier = Modifier.weight(1f),
                onClick = { onSelect(0) },
            )
            NavItem(
                selected = selected == 1,
                icon = Icons.AutoMirrored.Rounded.List,
                label = if (logCount > 0) "日志 · $logCount" else "日志",
                modifier = Modifier.weight(1f),
                onClick = { onSelect(1) },
            )
            NavItem(
                selected = selected == 2,
                icon = Icons.Rounded.Info,
                label = "关于",
                modifier = Modifier.weight(1f),
                onClick = { onSelect(2) },
            )
        }
    }
}

@Composable
private fun NavItem(
    selected: Boolean,
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val alpha by animateFloatAsState(if (pressed) 0.65f else 1f, label = "navAlpha")
    Box(
        modifier = modifier
            .graphicsLayer { this.alpha = alpha }
            .clip(RoundedCornerShape(15.dp))
            .background(if (selected) CardBgElevated else Color.Transparent)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                icon,
                contentDescription = label,
                tint = if (selected) Accent else TextTertiary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                label,
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) TextPrimary else TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/* ----------------------------------------------------------- control tab */

@Composable
private fun ControlPage(
    rootLabel: String,
    rootDetail: String,
    rootDot: Color,
    shizukuLabel: String,
    shizukuDot: Color,
    statusText: String,
    statusColor: Color,
    runLabel: String,
    runEnabled: Boolean,
    isRunning: Boolean,
    isSoftRebooting: Boolean,
    moduleMode: Boolean,
    autoSoftReboot: Boolean,
    ksuVersion: String,
    targetLabel: String,
    onRun: () -> Unit,
    onModuleToggle: (Boolean) -> Unit,
    onAutoSoftRebootToggle: (Boolean) -> Unit,
    onKsuVersionChange: (String) -> Unit,
    onSoftRebootNow: () -> Unit,
    onFixKernelFeatures: () -> Unit,
    onExportLogs: () -> Unit,
    onOpenManager: () -> Unit,
    onOpenLsposed: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(4.dp))

        StatusHero(
            rootLabel = rootLabel,
            rootDetail = rootDetail,
            rootDot = rootDot,
            shizukuLabel = shizukuLabel,
            shizukuDot = shizukuDot,
            statusText = statusText,
            statusColor = statusColor,
            targetLabel = targetLabel,
        )

        Spacer(Modifier.height(16.dp))

        PrimaryAction(
            runLabel = runLabel,
            enabled = runEnabled && !isRunning && !isSoftRebooting,
            isRunning = isRunning,
            onClick = onRun,
        )

        Spacer(Modifier.height(26.dp))

        SectionHeader("运行设置", "按需开启")
        Spacer(Modifier.height(10.dp))
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = CardBg,
            border = BorderStroke(1.dp, BorderColor),
        ) {
            Column {
                DriverRow(
                    value = ksuVersion,
                    enabled = !isRunning && !isSoftRebooting,
                    onChange = onKsuVersionChange,
                )
                Hairline()
                SettingRow(
                    title = "加载 LSPosed / 模块",
                    subtitle = if (moduleMode) "模块模式 · 跑 module stage；需框架软重启激活 LSPosed" else "标准模式 · 最快最稳，不加载模块",
                    checked = moduleMode,
                    enabled = !isRunning && !isSoftRebooting,
                    onCheckedChange = onModuleToggle,
                )
                if (moduleMode) {
                    Hairline()
                    SettingRow(
                        title = "Root 后自动软重启",
                        subtitle = if (autoSoftReboot) "Root 成功后重启框架（zygote）激活模块，不重启内核" else "已关闭 · 需手动点「手动软重启」",
                        checked = autoSoftReboot,
                        enabled = !isRunning && !isSoftRebooting,
                        onCheckedChange = onAutoSoftRebootToggle,
                    )
                }
            }
        }

        Spacer(Modifier.height(26.dp))

        SectionHeader("快捷操作", "常用工具")
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ActionTile(
                icon = Icons.Rounded.Refresh,
                title = "手动软重启",
                subtitle = if (isSoftRebooting) "正在执行…" else "激活 LSPosed",
                enabled = !isRunning && !isSoftRebooting,
                modifier = Modifier.weight(1f),
                onClick = onSoftRebootNow,
            )
            ActionTile(
                icon = Icons.Rounded.Build,
                title = "修复特性",
                subtitle = if (isRunning || isSoftRebooting) "请稍候" else "feature load",
                enabled = !isRunning && !isSoftRebooting,
                modifier = Modifier.weight(1f),
                onClick = onFixKernelFeatures,
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ActionTile(
                icon = Icons.Rounded.Settings,
                title = "KernelSU",
                subtitle = "打开管理器",
                modifier = Modifier.weight(1f),
                onClick = onOpenManager,
            )
            ActionTile(
                icon = Icons.Rounded.Layers,
                title = "LSPosed",
                subtitle = "打开管理器",
                modifier = Modifier.weight(1f),
                onClick = onOpenLsposed,
            )
        }
        Spacer(Modifier.height(10.dp))
        ActionTile(
            icon = Icons.Rounded.Download,
            title = "导出诊断日志",
            subtitle = "保存到下载目录 · 便于排查失败原因",
            modifier = Modifier.fillMaxWidth(),
            onClick = onExportLogs,
        )

        Spacer(Modifier.height(24.dp))
        Text(
            "重启后自动恢复 · 不写 boot / 分区",
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
            fontSize = 10.sp,
            color = TextTertiary,
        )
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun StatusHero(
    rootLabel: String,
    rootDetail: String,
    rootDot: Color,
    shizukuLabel: String,
    shizukuDot: Color,
    statusText: String,
    statusColor: Color,
    targetLabel: String,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        color = CardBg,
        border = BorderStroke(1.dp, BorderColor),
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(rootDot.copy(alpha = 0.14f))
                        .border(1.dp, rootDot.copy(alpha = 0.25f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (rootDot == Accent) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                        contentDescription = null,
                        tint = rootDot,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        rootLabel,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        rootDetail,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = TextSecondary,
                    )
                }
            }

            if (statusText.isNotBlank()) {
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(13.dp))
                        .background(InsetBg)
                        .border(1.dp, BorderColor, RoundedCornerShape(13.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Box(
                        modifier = Modifier
                            .padding(top = 5.dp)
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(statusColor),
                    )
                    Spacer(Modifier.width(9.dp))
                    Text(
                        statusText,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = statusColor,
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(DividerColor))
            Spacer(Modifier.height(13.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "SHIZUKU",
                        fontSize = 9.sp,
                        letterSpacing = 1.2.sp,
                        color = TextTertiary,
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(shizukuDot),
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(
                            shizukuLabel,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = when (shizukuDot) {
                                Accent -> Accent
                                Danger -> Danger
                                else -> Warn
                            },
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        "目标固件",
                        fontSize = 9.sp,
                        letterSpacing = 1.2.sp,
                        color = TextTertiary,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (targetLabel.isBlank()) "不支持" else targetLabel,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun PrimaryAction(
    runLabel: String,
    enabled: Boolean,
    isRunning: Boolean,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed && enabled) 0.975f else 1f, label = "primaryScale")
    val bg = when {
        isRunning -> PrimaryBtnRunningBg
        enabled -> PrimaryBtnBg
        else -> PrimaryBtnDisabledBg
    }
    val fg = when {
        isRunning -> Accent
        enabled -> PrimaryBtnFg
        else -> PrimaryBtnDisabledFg
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(62.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(20.dp))
            .background(bg)
            .border(
                1.dp,
                when {
                    isRunning -> Accent.copy(alpha = 0.45f)
                    enabled -> Color.Transparent
                    else -> BorderColor
                },
                RoundedCornerShape(20.dp),
            )
            .clickable(
                interactionSource = interaction,
                indication = androidx.compose.foundation.LocalIndication.current,
                enabled = enabled && !isRunning,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (isRunning) {
                CircularProgressIndicator(
                    modifier = Modifier.size(17.dp),
                    strokeWidth = 2.dp,
                    color = Accent,
                )
                Spacer(Modifier.width(10.dp))
            } else if (enabled) {
                Icon(
                    Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(6.dp))
            }
            Text(
                if (isRunning) "执行中…（最多 7 分钟）" else runLabel,
                color = fg,
                fontSize = if (isRunning) 15.sp else 17.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun DriverRow(
    value: String,
    enabled: Boolean,
    onChange: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 14.dp),
    ) {
        Text(
            "KSU 内核驱动",
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = TextPrimary,
        )
        Spacer(Modifier.height(3.dp))
        Text(
            when (value) {
                "331" -> "3.3.1 KDP · 跑 module stage，配官方 v3.3.1 管理器"
                "332" -> "3.3.2 KDP · 最新实验版，配官方 v3.3.2 管理器"
                else -> "3.2.5 · 稳定默认，配 KernelSU 3.2.5 管理器"
            },
            fontSize = 11.sp,
            lineHeight = 15.sp,
            color = TextSecondary,
        )
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DriverChip("3.2.5", selected = value == "32525", enabled = enabled, modifier = Modifier.weight(1f)) { onChange("32525") }
            DriverChip("3.3.1", selected = value == "331", enabled = enabled, modifier = Modifier.weight(1f)) { onChange("331") }
            DriverChip("3.3.2", selected = value == "332", enabled = enabled, modifier = Modifier.weight(1f)) { onChange("332") }
        }
    }
}

@Composable
private fun DriverChip(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed && enabled) 0.95f else 1f, label = "driverChipScale")
    Box(
        modifier = modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(11.dp))
            .background(if (selected) AccentSoft else InsetBg)
            .border(
                1.dp,
                if (selected) Accent.copy(alpha = 0.55f) else BorderColor,
                RoundedCornerShape(11.dp),
            )
            .clickable(
                interactionSource = interaction,
                indication = androidx.compose.foundation.LocalIndication.current,
                enabled = enabled,
                onClick = onClick,
            )
            .padding(horizontal = 11.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) Accent else TextSecondary,
        )
    }
}

@Composable
private fun SettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (enabled) TextPrimary else TextTertiary,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                subtitle,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                color = if (enabled) TextSecondary else TextTertiary,
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = SwitchCheckedThumb,
                checkedTrackColor = Accent,
                uncheckedThumbColor = SwitchUncheckedThumb,
                uncheckedTrackColor = SwitchUncheckedTrack,
                uncheckedBorderColor = SwitchUncheckedBorder,
            ),
        )
    }
}

@Composable
private fun ActionTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed && enabled) 0.97f else 1f, label = "tileScale")
    Row(
        modifier = modifier
            .height(72.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale; alpha = if (enabled) 1f else 0.45f }
            .clip(RoundedCornerShape(19.dp))
            .background(CardBg)
            .border(1.dp, BorderColor, RoundedCornerShape(19.dp))
            .clickable(
                interactionSource = interaction,
                indication = androidx.compose.foundation.LocalIndication.current,
                enabled = enabled,
                onClick = onClick,
            )
            .padding(horizontal = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(AccentSoft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = Accent,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                subtitle,
                fontSize = 10.sp,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/* -------------------------------------------------------------- log tab */

@Composable
private fun LogPage(
    logs: List<String>,
    onExportLogs: () -> Unit,
    onClearLogs: () -> Unit,
) {
    val listState = rememberLazyListState()
    LaunchedEffect(logs.size) {
        if (logs.isNotEmpty()) {
            listState.animateScrollToItem(logs.size - 1)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "运行日志",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    "共 ${logs.size} 行",
                    fontSize = 11.sp,
                    color = TextSecondary,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallActionButton(
                    icon = Icons.Rounded.DeleteSweep,
                    label = "清空",
                    onClick = onClearLogs,
                )
                SmallActionButton(
                    icon = Icons.Rounded.Download,
                    label = "导出",
                    onClick = onExportLogs,
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            shape = RoundedCornerShape(22.dp),
            color = CardBg,
            border = BorderStroke(1.dp, BorderColor),
        ) {
            if (logs.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            Icons.AutoMirrored.Rounded.List,
                            contentDescription = null,
                            tint = TextTertiary,
                            modifier = Modifier.size(26.dp),
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "暂无日志",
                            fontSize = 12.sp,
                            color = TextSecondary,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "执行 Root 或操作后将在此实时显示",
                            fontSize = 10.sp,
                            color = TextTertiary,
                        )
                    }
                }
            } else {
                val visible = logs
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    itemsIndexed(visible) { index, raw ->
                        val line = raw.replace("\r", "")
                        val lower = line.lowercase()
                        val color = when {
                            lower.contains("error") || lower.contains("fail") || lower.contains("已阻止") -> Danger
                            lower.contains("warn") || lower.contains("注意") -> Warn
                            lower.contains("success") || lower.contains("ok") || lower.contains("通过") -> Accent
                            else -> LogText
                        }
                        Row(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                (index + 1).toString().padStart(3, '0'),
                                fontSize = 9.sp,
                                lineHeight = 15.sp,
                                fontFamily = FontFamily.Monospace,
                                color = TextTertiary,
                                modifier = Modifier.width(30.dp),
                            )
                            Text(
                                line,
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                fontFamily = FontFamily.Monospace,
                                color = color,
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun SmallActionButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.96f else 1f, label = "smallBtnScale")
    Row(
        modifier = Modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(13.dp))
            .background(AccentSoft)
            .border(1.dp, Accent.copy(alpha = 0.28f), RoundedCornerShape(13.dp))
            .clickable(
                interactionSource = interaction,
                indication = androidx.compose.foundation.LocalIndication.current,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = Accent,
            modifier = Modifier.size(15.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = Accent,
        )
    }
}

/* ------------------------------------------------------------ about tab */

@Composable
private fun AboutPage(
    appVersion: String,
    updateState: UpdateUiState,
    onCheckUpdate: () -> Unit,
    onOpenUpdate: () -> Unit,
    onOpenRepo: () -> Unit,
    onOpenManager325: () -> Unit,
    onOpenManager331: () -> Unit,
    onOpenManager332: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(4.dp))
        Text(
            "关于与开源",
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = TextPrimary,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            "临时 Root 控制台 · 重启即失效",
            fontSize = 11.sp,
            color = TextSecondary,
        )

        Spacer(Modifier.height(16.dp))
        UpdateCard(
            appVersion = appVersion,
            state = updateState,
            onCheck = onCheckUpdate,
            onOpenUpdate = onOpenUpdate,
        )

        Spacer(Modifier.height(14.dp))
        RepoLinkCard(onClick = onOpenRepo)

        Spacer(Modifier.height(14.dp))
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = CardBg,
            border = BorderStroke(1.dp, BorderColor),
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Text(
                    "安全边界",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                )
                Spacer(Modifier.height(10.dp))
                BoundaryLine("重启后自动恢复，不在 /data 落盘任何持久化内容")
                BoundaryLine("不写入 boot / init_boot / 任何分区，不解除 bootloader 锁")
                BoundaryLine("同一 boot 只执行一次，失败或成功后请重启清场")
                BoundaryLine("内核 UAF 触发存在失败可能，最坏情况会 panic 重启")
            }
        }

        Spacer(Modifier.height(14.dp))
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = CardBg,
            border = BorderStroke(1.dp, BorderColor),
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Text(
                    "鸣谢 / 开源",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "本 App 站在以下研究 / 开源项目之上：",
                    fontSize = 10.sp,
                    color = TextSecondary,
                )
                Spacer(Modifier.height(12.dp))
                CreditLine("漏洞研究", "Hyunwoo Kim (@v4bel) · V4bel/InfinityCore — CVE-2026-98260 posix-cpu-timers UAF")
                CreditLine("利用引擎", "yoro1836/SamTimer — timer.c / offsets.h（MIT）")
                CreditLine("APK / UMH 流程", "RiosWesley/SamTimer — Shizuku UserService、KDP-safe UMH（MIT）")
                CreditLine("98260 集成 / KSU", "NanoTurtle1145/root-my-s24 — 98260 引擎与 KernelSU late-load（GPL-3.0）")
                CreditLine("KDP ksud / 流程", "BuSung-dev/Root-My-Galaxy-Payloads、NanoTurtle1145/root-my-s24 — 3.2.5 / 3.3.1 / 3.3.2 KDP ksud 资产")
                CreditLine("KernelSU", "tiann/KernelSU（GPL-3.0）")
                CreditLine("Shizuku", "RikkaApps/Shizuku（Apache-2.0）")
                CreditLine("DZK2 / DZJ3 / EZK5 / EZL2 适配 / App", "本项目（Galaxy S24 系列 · DZK2 / DZJ3 / EZK5 / EZL2 定标）——仅基于上述开源，未获原作者官方背书")
            }
        }

        Spacer(Modifier.height(14.dp))
        Text(
            "以上项目版权归各自作者所有；本 App 仅用于自有设备的安全研究，不提供任何担保。",
            fontSize = 10.sp,
            lineHeight = 15.sp,
            color = TextTertiary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(20.dp))
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = CardBg,
            border = BorderStroke(1.dp, BorderColor),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    "KernelSU 管理器下载",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "跳转到官方 GitHub Release，下载与内核驱动匹配的 APK",
                    fontSize = 10.sp,
                    color = TextSecondary,
                )
                Spacer(Modifier.height(12.dp))
                ManagerDownloadButton(
                    title = "KernelSU 3.2.5 管理器",
                    subtitle = "versionCode 32525 · 配 3.2.5 驱动",
                    onClick = onOpenManager325,
                )
                Spacer(Modifier.height(8.dp))
                ManagerDownloadButton(
                    title = "KernelSU 3.3.1 管理器",
                    subtitle = "versionCode 32680 · 配 3.3.1 KDP 驱动",
                    onClick = onOpenManager331,
                )
                Spacer(Modifier.height(8.dp))
                ManagerDownloadButton(
                    title = "KernelSU 3.3.2 管理器",
                    subtitle = "versionCode 32767 · 配 3.3.2 KDP 驱动",
                    onClick = onOpenManager332,
                )
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun ManagerDownloadButton(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.98f else 1f, label = "mgrBtnScale")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(16.dp))
            .background(InsetBg)
            .border(1.dp, BorderColor, RoundedCornerShape(16.dp))
            .clickable(
                interactionSource = interaction,
                indication = androidx.compose.foundation.LocalIndication.current,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(AccentSoft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.Download,
                contentDescription = null,
                tint = Accent,
                modifier = Modifier.size(17.dp),
            )
        }
        Spacer(Modifier.width(11.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                subtitle,
                fontSize = 10.sp,
                color = TextSecondary,
            )
        }
        Spacer(Modifier.width(8.dp))
        Icon(
            Icons.AutoMirrored.Rounded.OpenInNew,
            contentDescription = "下载管理器",
            tint = Accent,
            modifier = Modifier.size(17.dp),
        )
    }
}

@Composable
private fun UpdateCard(
    appVersion: String,
    state: UpdateUiState,
    onCheck: () -> Unit,
    onOpenUpdate: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = CardBg,
        border = BorderStroke(1.dp, BorderColor),
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(AccentSoft),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.Refresh,
                        contentDescription = null,
                        tint = Accent,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.update_title),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        stringResource(R.string.update_subtitle_fmt, appVersion),
                        fontSize = 10.sp,
                        color = TextSecondary,
                    )
                }
                if (state is UpdateUiState.Checking) {
                    Spacer(Modifier.width(8.dp))
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = Accent,
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            when (state) {
                UpdateUiState.Idle -> {
                    Text(
                        stringResource(R.string.update_idle),
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        color = TextSecondary,
                    )
                    Spacer(Modifier.height(10.dp))
                    SmallActionButton(
                        icon = Icons.Rounded.Refresh,
                        label = stringResource(R.string.update_check),
                        onClick = onCheck,
                    )
                }
                UpdateUiState.Checking -> {
                    Text(
                        stringResource(R.string.update_checking),
                        fontSize = 11.sp,
                        color = TextSecondary,
                    )
                }
                is UpdateUiState.UpToDate -> {
                    Text(
                        stringResource(R.string.update_up_to_date),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Accent,
                    )
                    Spacer(Modifier.height(10.dp))
                    SmallActionButton(
                        icon = Icons.Rounded.Refresh,
                        label = stringResource(R.string.update_recheck),
                        onClick = onCheck,
                    )
                }
                is UpdateUiState.Available -> {
                    UpdateAvailableContent(
                        info = state.info,
                        onOpenUpdate = onOpenUpdate,
                        onCheck = onCheck,
                    )
                }
                is UpdateUiState.Error -> {
                    Text(
                        state.message,
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        color = Danger,
                    )
                    Spacer(Modifier.height(10.dp))
                    SmallActionButton(
                        icon = Icons.Rounded.Refresh,
                        label = stringResource(R.string.update_recheck),
                        onClick = onCheck,
                    )
                }
            }
        }
    }
}

@Composable
private fun UpdateAvailableContent(
    info: UpdateInfo,
    onOpenUpdate: () -> Unit,
    onCheck: () -> Unit,
) {
    Text(
        stringResource(R.string.update_available_fmt, info.version),
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        color = Accent,
    )
    Spacer(Modifier.height(10.dp))
    Text(
        stringResource(R.string.update_notes_title),
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        color = TextPrimary,
    )
    Spacer(Modifier.height(4.dp))
    Text(
        info.notes.ifBlank { stringResource(R.string.update_notes_empty) },
        fontSize = 11.sp,
        lineHeight = 17.sp,
        color = TextSecondary,
    )
    Spacer(Modifier.height(12.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        UpdateReleaseButton(
            label = stringResource(R.string.update_open_release),
            onClick = onOpenUpdate,
            modifier = Modifier.weight(1f),
        )
        SmallActionButton(
            icon = Icons.Rounded.Refresh,
            label = stringResource(R.string.update_recheck),
            onClick = onCheck,
        )
    }
}

@Composable
private fun UpdateReleaseButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.98f else 1f, label = "updateBtnScale")
    Row(
        modifier = modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(13.dp))
            .background(AccentSoft)
            .border(1.dp, Accent.copy(alpha = 0.28f), RoundedCornerShape(13.dp))
            .clickable(
                interactionSource = interaction,
                indication = androidx.compose.foundation.LocalIndication.current,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.AutoMirrored.Rounded.OpenInNew,
            contentDescription = null,
            tint = Accent,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(7.dp))
        Text(
            label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = Accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun RepoLinkCard(onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.98f else 1f, label = "repoScale")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(20.dp))
            .background(CardBg)
            .border(1.dp, Accent.copy(alpha = 0.24f), RoundedCornerShape(20.dp))
            .clickable(
                interactionSource = interaction,
                indication = androidx.compose.foundation.LocalIndication.current,
                onClick = onClick,
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(AccentSoft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.Layers,
                contentDescription = null,
                tint = Accent,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                stringResource(R.string.repo_title),
                fontSize = 11.sp,
                color = TextSecondary,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                stringResource(R.string.repo_url),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = Accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Icon(
            Icons.AutoMirrored.Rounded.OpenInNew,
            contentDescription = "打开仓库",
            tint = Accent,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun BoundaryLine(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .padding(top = 5.dp)
                .size(4.dp)
                .clip(CircleShape)
                .background(Accent.copy(alpha = 0.7f)),
        )
        Spacer(Modifier.width(9.dp))
        Text(
            text,
            fontSize = 11.sp,
            lineHeight = 16.sp,
            color = TextSecondary,
        )
    }
}

@Composable
private fun CreditLine(label: String, value: String) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Text(
            label,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            color = Accent,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            value,
            fontSize = 10.sp,
            lineHeight = 14.sp,
            color = TextSecondary,
        )
    }
}

/* --------------------------------------------------------------- shared */

@Composable
private fun SectionHeader(title: String, hint: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = TextPrimary,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            hint,
            fontSize = 10.sp,
            color = TextTertiary,
        )
    }
}

@Composable
private fun Hairline() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp)
            .height(1.dp)
            .background(DividerColor),
    )
}
