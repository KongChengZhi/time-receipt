package com.timereceipt.app.ui.soft

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.timereceipt.app.platform.ManagedApp
import com.timereceipt.app.platform.PermissionTarget
import com.timereceipt.app.ui.receipt.DashedDivider
import com.timereceipt.app.ui.receipt.EmptyReceiptHint
import com.timereceipt.app.ui.receipt.PermissionBanner
import com.timereceipt.app.ui.receipt.ReceiptCheck
import com.timereceipt.app.ui.receipt.monoStyle
import com.timereceipt.app.ui.receipt.rememberReceiptPalette

/**
 * 形态 2 · 设置页。
 *
 * 四块：
 * 1. 总开关（软拦截的开关）；
 * 2. 被管控应用清单（iOS 不支持自绘清单 → 走系统选择器）；
 * 3. 权限引导（无障碍 / 通知）；
 * 4. 一句实话：这个版本做什么、不做什么。
 *
 * 勾选用自绘的 [ReceiptCheck]（20dp 方格 + 48dp 触摸占位，墨底纸勾），
 * 不用 Material Checkbox。
 */
@Composable
fun SoftSettingsTab(
    vm: SoftViewModel,
    onRequestNotification: () -> Unit
) {
    val state = vm.state
    val palette = rememberReceiptPalette()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {

        // ── 总开关 ──────────────────────────────────────────────
        SoftPaperPanel(title = "总开关") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ReceiptCheck(
                    checked = state.enabled,
                    onCheckedChange = { vm.setEnabled(it) },
                    motionEnabled = vm.motionEnabled
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "开启软拦截",
                        style = monoStyle(14.sp, palette.ink, bold = true),
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "开启后，你进入被管控的应用时会看到一张小票。划走就继续用，不计时、不记账。",
                        style = monoStyle(12.sp, palette.inkMuted)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // ── 被管控的应用 ────────────────────────────────────────
        SoftPaperPanel(
            title = "被管控的应用",
            subtitle = "已管控 " + state.managedPackages.size + " 个"
        ) {
            if (vm.supportsEnumeration) {
                if (state.apps.isEmpty()) {
                    EmptyReceiptHint(
                        text = "还没有可管控的应用",
                        hint = "应用清单还在读取，稍等一下"
                    )
                } else {
                    state.apps.forEachIndexed { index, app ->
                        if (index > 0) {
                            DashedDivider(modifier = Modifier.padding(vertical = 8.dp))
                        }
                        SoftManagedAppRow(
                            app = app,
                            managed = state.managedPackages.contains(app.id),
                            onToggle = { checked -> vm.toggleManaged(app.id, checked) },
                            motionEnabled = vm.motionEnabled
                        )
                    }
                }
            } else {
                // iOS：拿不到可枚举清单（FamilyActivityPicker 返回不透明 token）。
                Text(
                    text = "本机不支持自绘应用清单，请用系统选择器挑选要管控的应用。",
                    style = monoStyle(12.sp, palette.inkMuted)
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "用系统选择器挑选",
                    style = monoStyle(13.sp, palette.ink, bold = true),
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clickable { vm.openSystemPicker() }
                        .padding(horizontal = 6.dp, vertical = 6.dp)
                )
                if (state.managedPackages.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    DashedDivider()
                    Spacer(modifier = Modifier.height(8.dp))
                    state.managedPackages.forEach { id ->
                        SoftManagedAppRow(
                            app = ManagedApp(id = id, label = null, iconRef = null),
                            managed = true,
                            onToggle = { checked -> vm.toggleManaged(id, checked) },
                            motionEnabled = vm.motionEnabled
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // ── 权限 ────────────────────────────────────────────────
        SoftPaperPanel(title = "权限") {
            if (state.accessibilityOk) {
                Text(
                    text = "无障碍服务 · 已开启",
                    style = monoStyle(13.sp, palette.ink)
                )
            } else {
                PermissionBanner(
                    text = "无障碍服务还没开。开着才能在进入被管控应用时弹小票。",
                    actionText = "去设置",
                    onAction = { vm.openPermissionSettings(PermissionTarget.ACCESSIBILITY_SETTINGS) }
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            DashedDivider()
            Spacer(modifier = Modifier.height(10.dp))

            if (state.notificationsGranted) {
                Text(
                    text = "通知 · 已授权",
                    style = monoStyle(13.sp, palette.ink)
                )
            } else {
                val permanentlyDenied = vm.notificationPermanentlyDenied()
                PermissionBanner(
                    text = if (permanentlyDenied) {
                        "通知权限被拒绝了，系统不会再弹框，只能去设置里开。"
                    } else {
                        "还没有通知权限。授权后才能收到提醒。"
                    },
                    actionText = if (permanentlyDenied) "去设置" else "去授权",
                    onAction = {
                        if (permanentlyDenied) {
                            vm.openPermissionSettings(PermissionTarget.NOTIFICATION_SETTINGS)
                        } else {
                            onRequestNotification()
                        }
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // ── 一句实话 ────────────────────────────────────────────
        SoftPaperPanel(title = "关于", secondary = true) {
            Text(
                text = "这个版本只做两件事：进被管控应用时弹一张小票，和你写下今天要做的事。" +
                    "它不计时、不记账、不写欠条；划走没有任何代价。",
                style = monoStyle(12.sp, palette.inkMuted)
            )
        }

        Spacer(modifier = Modifier.height(18.dp))
    }
}

/** 一行被管控应用：勾选框 + 显示名 + id。 */
@Composable
private fun SoftManagedAppRow(
    app: ManagedApp,
    managed: Boolean,
    onToggle: (Boolean) -> Unit,
    motionEnabled: Boolean
) {
    val palette = rememberReceiptPalette()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (managed) palette.bannerBg else Color.Transparent)
            .padding(horizontal = 6.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ReceiptCheck(
            checked = managed,
            onCheckedChange = onToggle,
            motionEnabled = motionEnabled
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = app.displayLabel,
                style = monoStyle(14.sp, palette.ink)
            )
            Text(
                text = app.id,
                style = monoStyle(12.sp, palette.inkMuted)
            )
        }
    }
}
