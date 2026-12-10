# 时间小票 · T7 真机验证 runbook（2026-12-04 实测可复现）

> 设备：`adb -s f6741974`（小米 M332BF，Android 17 / SDK 37，1280×2772）。
> 本文件记录 T7 最后集成时**实际跑通**的命令序列。照做即可重跑验收矩阵。
> 约定：所有 adb 命令前先在 PowerShell 里执行 `[Console]::OutputEncoding = [System.Text.Encoding]::UTF8`，
> 否则中文输出会被 GBK 解码成乱码。**不要**给 adb 传中文参数（会被 GBK 编码破坏）。

## ⚠️ 必读 · 调试广播已加 signature 权限（2026-12-06 起）

root 已给 debug 源集的 `DebugConfigReceiver` 加了 **signature 级权限**
`com.timereceipt.app.permission.DEBUG`（见 `app/src/debug/AndroidManifest.xml`）。

- **普通 `adb shell`（uid 2000）发 `DEBUG_SET` / `DEBUG_DUMP` 现在会被系统拒绝**
  （`SecurityException: Permission Denial: ... requires com.timereceipt.app.permission.DEBUG`）。
  本文件里所有旧的 `adb shell "am broadcast -n .../DebugConfigReceiver ..."` 形式**已全部改掉**。
- **正确形式（run-as：以应用 uid 发送，天然持有 signature 权限）**：

  ```powershell
  # 通用形式：把 <action> 与 extras 换成实际值
  adb -s f6741974 shell "run-as com.timereceipt.app am broadcast --user 0 -n com.timereceipt.app/.debug.DebugConfigReceiver -a com.timereceipt.app.DEBUG_SET --ei dailyLimit 90"
  adb -s f6741974 shell "run-as com.timereceipt.app am broadcast --user 0 -n com.timereceipt.app/.debug.DebugConfigReceiver -a com.timereceipt.app.DEBUG_DUMP"
  ```

  - 前提：装的是 **debug 包**（`run-as` 要求应用 debuggable；release 包不行）。
  - **必须带 `-n` 组件名**：只给 `-a` 的隐式广播会被 Android 8+ 隐式广播限制丢弃。
  - **空字符串 extra**：`--es packages ''` 必须写在整条远程命令的引号里
    （adb shell 拆成多个参数时空参数会丢失，曾导致 dailyLimit 被吞成 pkg 名）。
- **模拟器替代路径**：`adb -s emulator-5554 root` 之后 adb 以 root 身份运行，
  root 天然被授予全部权限，可直接用普通形式：
  `adb -s emulator-5554 shell "am broadcast -n com.timereceipt.app/.debug.DebugConfigReceiver -a com.timereceipt.app.DEBUG_DUMP"`。
- **RefundReceiver（退货链路）** 本来就是 run-as + `-n` 形式（§2 注 1、§3 第 6 项），本次保持不变。

> 本节由 W7 于 2026-12-06 按 Verifier 复核 P3-e 更新；`app/src/debug/` 源码非本人归属，未改动。

---

## 0. 前置

```powershell
# 构建（规则 6：中文路径必须走 ASCII 盘符跑单测；assembleDebug 也统一从这里跑）
subst X: D:\Minimax工作区\time-receipt   # 已映射则跳过，不要解除
Set-Location X:\
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:testDebugUnitTest    # 期望 49/49 全绿
```

- 验证前请用户**手动解锁屏幕**（MIUI 锁屏挡注入手势）。本机无安全锁
  （`settings get secure lockscreen.password_type` = null、`dumpsys trust` 的 `deviceLocked=0`）。
  息屏唤醒后的滑动锁屏 `wm dismiss-keyguard` **实测无效**（showing 仍 true）；
  但实测滑动锁挂着不影响前台事件/通知/adb 广播，测试可继续；锁屏留给用户手滑解除。
- 测试全程 `svc power stayon true` 保持常亮（息屏保活项除外），**测完必须恢复 false**。

## 1. 干净安装 + 权限 + 服务绑定

```powershell
adb -s f6741974 uninstall com.timereceipt.app
adb -s f6741974 install -r 'D:\Minimax工作区\time-receipt\app\build\outputs\apk\debug\app-debug.apk'
# 坑：MIUI 可能首次报 INSTALL_FAILED_USER_RESTRICTED（USB 安装确认拦截），原样重试一次即成功（实测）。
adb -s f6741974 shell "pm grant com.timereceipt.app android.permission.POST_NOTIFICATIONS"
# 重装会清空无障碍开关，必须重设：
adb -s f6741974 shell "settings put secure enabled_accessibility_services com.timereceipt.app/com.timereceipt.app.service.ReceiptAccessibilityService"
adb -s f6741974 shell "settings put secure accessibility_enabled 1"
adb -s f6741974 shell "svc power stayon true"
adb -s f6741974 shell "am start -n com.timereceipt.app/.MainActivity"   # 让服务绑定一次
Start-Sleep -Seconds 4
adb -s f6741974 shell "dumpsys accessibility | grep 'Bound services'"   # 期望含 label=时间小票
adb -s f6741974 logcat -c                                                # 崩溃监控起点（验收 12）
```

状态断言统一用调试广播（debug 源集，exported=true；应用非 stopped 态无需 -f 32；
**已加 signature 权限，必须用 run-as 形式，见文件头「必读」节**）：

```powershell
adb -s f6741974 shell "run-as com.timereceipt.app am broadcast --user 0 -n com.timereceipt.app/.debug.DebugConfigReceiver -a com.timereceipt.app.DEBUG_DUMP"
Start-Sleep -Seconds 1
adb -s f6741974 logcat -d -s TimeReceiptDebug     # 每行 key=value：settings + today() 全量
# 改配置（extras 全可选）：--ez enabled / --es packages / --ei dailyLimit / --ei sessionLimit
#   / --es level LIGHT|STRONG / --ei unitsPerHour / --es unitName / --es subjectName
#   / --el graceUntil 0 / --el lastRemindedAt 0   （后两项作用于全部管控包，用于复位宽限/冷却）
```

通知断言：`adb -s f6741974 shell "dumpsys notification --noredact"`，看
`pkg=com.timereceipt.app ... id=2001`、`channel=receipt_light|receipt_strong`、
`android.title` / `android.text` / `actions` / `fullscreenIntent=null`。
进程存活：`adb -s f6741974 shell "pidof com.timereceipt.app"`。
前台判定：`adb -s f6741974 shell "dumpsys window | grep mCurrentFocus"`。

## 2. 五个实测坑（务必照做）

1. **`uiautomator dump` 会临时 unbind 无障碍服务约 1.1 秒**（logcat 可见
   `service disconnected (onUnbind)` → 1 秒后 `service connected`），重绑时服务会话清零。
   这是 UiAutomation 的系统行为，不是应用缺陷，真实用户不会触发。
   → 定位 UI 一律用 `screencap -p /data/local/tmp/x.png` + `adb pull` + 读图；
   确需 dump 时，dump 后等 2 秒、用 DEBUG_DUMP 复验 `serviceConnected=true`，
   并重新制造一次 home→App 切换再继续计时类断言。
2. **中文输入法拦截 `input text`**：字母会进拼音候选框而不进输入框。
   → 要中文：点候选词（如候选 1「知乎」）完成提交；要纯 ASCII：`input text 'abc'` 后
   `input keyevent 66`（回车把原始字母提交进输入框）。
3. **Compose 布局随错误提示消失整体上移**：备注从非法变合法后提交按钮坐标会变，
   用旧坐标会点到「取消」（= 不写单直接 finish）。→ 每次输入状态变化后重新截图定坐标再点。
4. **注 1 · HyperOS 通知栏不显示 action 按钮**：本机上通知卡片无展开手势（单指下滑=滚动列表）、
   heads-up 横幅被 MIUI 每应用悬浮开关抑制（全局 `heads_up_notifications_enabled=1` 也没用）。
   因此「点退货按钮」无法以手指坐标完成。runbook 认可的等价路径：
   `adb -s f6741974 shell run-as com.timereceipt.app am broadcast --user 0 -n com.timereceipt.app/.RefundReceiver -a com.timereceipt.app.ACTION_REFUND --es pkg <pkg> --es trigger <TRIGGER> --ei notifId 2001`
   **必须带 `-n` 显式组件**：只给 `-a` 的隐式广播会被 Android 8+ 隐式广播限制丢弃（实测 receiver 无反应）。
   按钮→PendingIntent 的接线另用 `dumpsys notification` 的 actions 段核验。
5. **注 2 · MIUI「后台弹出界面」权限（MIUIOP 10021）默认拒绝**：退货回桌面的 HOME intent
   会被 `ActivityTaskManager: Abort background activity starts from <uid>` 静默拦截
   （合成广播无通知按钮自带的 BAL 豁免 token；真实按钮点击有 AOSP 豁免但 MIUI 此 op 仍可能拦）。
   测试期用 `adb -s f6741974 shell appops set com.timereceipt.app 10021 allow` 放行（等价用户手动确认）。
   **真实用户需要在 MIUI 权限管理里允许「后台弹出界面」，否则退货后回不了桌面**——
   与自启动/省电同属小米手动确认项，README 应写明。

截图统一：`adb shell screencap -p /data/local/tmp/final-NN.png` +
`adb pull /data/local/tmp/final-NN.png shots\final-NN-<name>.png`，每张读图确认。
（不要 `adb exec-out screencap > file`：PowerShell 5.1 的重定向会破坏二进制。）

## 3. 验收矩阵命令序列

### 1 首次启动引导卡
准备完成后 MainActivity 停留在今日 Tab：
`screencap` → `shots/final-01-onboarding.png`。
断言：1 无障碍服务=已完成、2 通知权限=已完成、3 小米自启动=请手动确认、4 省电白名单=请手动确认。

### 2 真实触摸配置管控
底部 Tab 坐标（1280×2772）：今日(204,2623) 商品(640,2623) 账单(1075,2623)。
```powershell
adb -s f6741974 shell "input tap 640 2623"          # 商品 Tab
adb -s f6741974 shell "input tap 642 574"           # 搜索框
adb -s f6741974 shell "input text 'zhihu'"          # 进拼音候选
adb -s f6741974 shell "input tap 200 797"           # 点候选 1「知乎」→ 搜索框=知乎
adb -s f6741974 shell "input tap 149 858"           # 勾选知乎行复选框
# DEBUG_DUMP 断言 packages=com.zhihu.android
adb -s f6741974 shell "input tap 204 2623"          # 今日 Tab
adb -s f6741974 shell "input swipe 640 2200 640 700 300"   # 下滑两次到总开关
adb -s f6741974 shell "input swipe 640 2200 640 700 300"
adb -s f6741974 shell "input tap 1105 2200"         # 启用管控开关
# DEBUG_DUMP 断言 enabled=true；商品 Tab 截图 shots/final-02-goods.png
```

### 3 轻提醒（home→知乎 制造冷启动切换）
```powershell
adb -s f6741974 shell "input keyevent 3"
Start-Sleep -Seconds 2
adb -s f6741974 shell "monkey -p com.zhihu.android -c android.intent.category.LAUNCHER 1"
Start-Sleep -Seconds 5
# 断言：dumpsys notification 有 id=2001 channel=receipt_light；
#   android.title=你在 知乎 已消费 0 分钟
#   android.text=应付 0 个单词。撕票需写备注，可赊账 5 分钟；退货则回去背单词。
#   actions=[撕票 · 再刷 5 分钟, 退货 · 回去学习]；fullscreenIntent=null；
#   mCurrentFocus 仍是 com.zhihu.android（不切屏）
adb -s f6741974 shell "cmd statusbar expand-notifications"
# screencap → shots/final-03-light.png
```

### 4 撕票链路
```powershell
adb -s f6741974 shell "input tap 642 1268"          # 通知栏里点本应用通知卡片 → CreditActivity
adb -s f6741974 shell "input tap 642 956"           # 备注输入框
adb -s f6741974 shell "input text 'abc'"; adb -s f6741974 shell "input keyevent 66"
# 截图确认：3 字符 → 输入框红框 + 提交按钮灰色；点提交(642,1607)后
#   DEBUG_DUMP receiptsCount 不变、焦点仍在 CreditActivity（禁用态行为断言）
adb -s f6741974 shell "input text 'def'"; adb -s f6741974 shell "input keyevent 66"   # 备注=abcdef
adb -s f6741974 shell "input tap 146 1311"          # 选 5 分钟（合法态布局坐标）
# 重新截图定提交按钮坐标（合法态中心约 (642,1523)）→ shots/final-04-credit.png
adb -s f6741974 shell "input tap 642 1523"          # 提交
# 断言 DEBUG_DUMP：receiptsCount=1；receipt[0] minutes=5 due=3 note=abcdef kind=CREDIT trigger=OPEN_APP；
#   graceUntil[pkg] - receipt[0].ts == 300000；通知 2001 消失；mCurrentFocus 回到知乎
```

### 5 宽限生效 / 复位
```powershell
# 前半：只清冷却、保留宽限；home 等 195 秒（>BREAK_MS=180s 会话断开）再回知乎 → 新会话本应触发
# OPEN_APP，但宽限期内必须无通知：
adb -s f6741974 shell "run-as com.timereceipt.app am broadcast --user 0 -n com.timereceipt.app/.debug.DebugConfigReceiver -a com.timereceipt.app.DEBUG_SET --el lastRemindedAt 0"
adb -s f6741974 shell "input keyevent 3"; Start-Sleep -Seconds 195
adb -s f6741974 shell "monkey -p com.zhihu.android -c android.intent.category.LAUNCHER 1"; Start-Sleep -Seconds 5
# 断言：通知 2001 计数=0（注意提交后 5 分钟内完成，宽限仍有效）
# 后半：复位宽限+冷却，再断开一次会话 → 提醒必须重新出现：
adb -s f6741974 shell "run-as com.timereceipt.app am broadcast --user 0 -n com.timereceipt.app/.debug.DebugConfigReceiver -a com.timereceipt.app.DEBUG_SET --el graceUntil 0 --el lastRemindedAt 0"
adb -s f6741974 shell "input keyevent 3"; Start-Sleep -Seconds 195
adb -s f6741974 shell "monkey -p com.zhihu.android -c android.intent.category.LAUNCHER 1"; Start-Sleep -Seconds 5
# 断言：通知 2001 重新出现，标题=你在 知乎 已消费 N 分钟（OPEN_APP）
```
（会话未满 3 分钟的 home→App 切换不算新会话、不触发 OPEN_APP，这是规格 §2 语义；
所以宽限断言必须用「断开满 3 分钟的新会话」制造触发条件，否则断言是空转。）

### 6 退货链路
先确保有一条待处理提醒（任一触发源）。HyperOS 隐藏 action 按钮（见 §2 注 1），用等价显式广播：
```powershell
# 先授 MIUI 后台弹出权限（见 §2 注 2），否则 HOME 被静默拦截：
adb -s f6741974 shell "appops set com.timereceipt.app 10021 allow"
adb -s f6741974 shell "run-as com.timereceipt.app am broadcast --user 0 -n com.timereceipt.app/.RefundReceiver -a com.timereceipt.app.ACTION_REFUND --es pkg com.zhihu.android --es trigger SESSION_LIMIT --ei notifId 2001"
Start-Sleep -Seconds 3
# 断言：DEBUG_DUMP refunds 比之前 +1、receiptsCount 不变；通知 2001 计数=0；
#   mCurrentFocus=com.miui.home/.launcher.Launcher；logcat 有「refund written」
```

### 7 强提醒 30 秒自停
```powershell
adb -s f6741974 shell "run-as com.timereceipt.app am broadcast --user 0 -n com.timereceipt.app/.debug.DebugConfigReceiver -a com.timereceipt.app.DEBUG_SET --es level STRONG --el lastRemindedAt 0"
adb -s f6741974 shell "monkey -p com.zhihu.android -c android.intent.category.LAUNCHER 1"
Start-Sleep -Seconds 36   # 期间保持知乎前台，不要切屏
adb -s f6741974 logcat -d -s TimeReceipt | Select-String 're-alert'
# 断言：posted level=STRONG 后 re-alert 1/5..5/5 间隔 6s，第 5 次同秒 auto-stop（~30s）；
#   通知 2001 计数仍=1；渠道 receipt_strong 的 mSound=android.resource://com.timereceipt.app/raw/printer
# 展开通知栏 screencap → shots/final-05-strong.png（自停后通知仍在）
```

### 8 今日额度文案
```powershell
adb -s f6741974 shell "run-as com.timereceipt.app am broadcast --user 0 -n com.timereceipt.app/.debug.DebugConfigReceiver -a com.timereceipt.app.DEBUG_SET --es level LIGHT --ei dailyLimit 1 --el lastRemindedAt 0"
Start-Sleep -Seconds 8    # 当日累计已 ≥60s 时下一个 tick 即触发；从 0 累计则需停满 ~60-70s
# 断言：android.title=今日额度已用尽（1 分钟）；android.text=再刷一分钟，账上就多 1 个单词。
Start-Sleep -Seconds 62   # 合计停知乎约 70s，通知应持续存在（60s 冷却后会以同文案重发一次，属规格允许）
# 展开通知栏 screencap → shots/final-06-daily-limit.png
```

### 9 单笔限额文案
```powershell
adb -s f6741974 shell "run-as com.timereceipt.app am broadcast --user 0 -n com.timereceipt.app/.debug.DebugConfigReceiver -a com.timereceipt.app.DEBUG_SET --ei dailyLimit 90 --ei sessionLimit 1 --el lastRemindedAt 0"
Start-Sleep -Seconds 8
# 断言：android.title=单笔已满 1 分钟 · 知乎；android.text=这 N 分钟应付 U 个单词。
#   N/U 与 logcat「tick +Ns pkg=... session=Xs」的会话秒数自洽：N=X/60、U=round(X/3600*40)
#   （DAILY_LIMIT 优先级高于 SESSION_LIMIT：第 8 项里 dailyLimit=1 且超额时标题必须是今日额度，已顺带验证）
```

### 10 界面联动
```powershell
adb -s f6741974 shell "input keyevent 3"        # 先回桌面停止累加，快照才稳定
adb -s f6741974 shell "am start -n com.timereceipt.app/.MainActivity"
Start-Sleep -Seconds 3
adb -s f6741974 shell "run-as com.timereceipt.app am broadcast --user 0 -n com.timereceipt.app/.debug.DebugConfigReceiver -a com.timereceipt.app.DEBUG_DUMP"
adb -s f6741974 logcat -d -s TimeReceiptDebug   # 记下 totalSeconds/perPackage/hourly/receipts/refunds
adb -s f6741974 shell "input tap 1075 2623"     # 账单 Tab；等 6s（VM 每 5s 刷新）
# screencap → shots/final-07-bills.png；下滑一屏再截一张工作图核对「本周账单/全部单据」
# 对照口径：大数字=formatDuration(totalSeconds)（>0 分钟时只显示分钟）；应付=round(total/3600*40)；
#   柱状图非零柱=hourly 非零下标；排行=perPackage 降序；本周=last7Days 合计；全部单据只含 CREDIT（REFUND 只计数）
adb -s f6741974 shell "input tap 204 2623"      # 今日 Tab；滑到合计+小票卷
# screencap → shots/final-08-today.png；对照：已用%=total/(dailyLimit*60) 取整；赊账/退货次数；小票卷备注
```

### 11 息屏保活（10 分钟）
```powershell
adb -s f6741974 shell "svc power stayon false"
adb -s f6741974 shell "input keyevent 26"       # 灭屏；记时间
Start-Sleep -Seconds 600
adb -s f6741974 shell "input keyevent 26"       # 唤醒
Start-Sleep -Seconds 2
adb -s f6741974 shell "wm dismiss-keyguard"     # 本机无安全锁；但 HyperOS 实测 dismiss 无效（showing 仍 true）
# 实测：滑动锁屏挂着也不影响前台事件/通知/adb 广播断言；锁屏留给用户手滑解除即可
# 断言：dumpsys accessibility 的 Bound services 仍含 label=时间小票；pidof 进程存活（与灭屏前同 pid）；
#   再 home→知乎 制造切换后通知 2001 重新出现（OPEN_APP）
# 注意：息屏期间 tick 间隔 >15s 的时间差被丢弃（设计如此），本项只断言「存活+提醒可用」，不断言时长累加
```

### 12 全程无崩溃
```powershell
adb -s f6741974 logcat -d | Select-String 'FATAL EXCEPTION' -Context 0,15
# 期望：无本应用进程（com.timereceipt.app）的 FATAL EXCEPTION
```

### 13 跨日日结
需 root 改系统时间，真机**未验证**；单测已覆盖：
`app/src/test/java/com/timereceipt/app/data/LedgerTest.kt` 的「跨日后今日清零且旧日期数据仍可查到」。

## 4. 收尾（恢复设备）

```powershell
adb -s f6741974 shell "svc power stayon false"
# 分两条：applySet 里宽限/冷却复位循环在 packages 写入**之后**执行，
# 同一条广播里先清空清单会导致复位循环遍历空集合、漏清 zhihu 的宽限/冷却。
adb -s f6741974 shell "run-as com.timereceipt.app am broadcast --user 0 -n com.timereceipt.app/.debug.DebugConfigReceiver -a com.timereceipt.app.DEBUG_SET --el graceUntil 0 --el lastRemindedAt 0"
adb -s f6741974 shell "run-as com.timereceipt.app am broadcast --user 0 -n com.timereceipt.app/.debug.DebugConfigReceiver -a com.timereceipt.app.DEBUG_SET --ez enabled false --es packages '' --ei dailyLimit 90 --ei sessionLimit 20 --es level LIGHT --ei unitsPerHour 40"
# unitName/subjectName 测试期间未改过，保持默认「个单词」「背单词」；APK 保持已安装
# 最后再 DEBUG_DUMP 一次确认：enabled=false packages=空 dailyLimit=90 sessionLimit=20 level=LIGHT unitsPerHour=40
# 宽限/冷却落盘另验（清单清空后 DUMP 不再打印 grace 行）：
adb -s f6741974 shell "run-as com.timereceipt.app cat shared_prefs/time_receipt_prefs.xml"
# 期望 grace_until_<pkg>=0、last_reminded_at_<pkg>=0；settings get global stay_on_while_plugged_in = 0
```

设备侧保留项（与通知权限/无障碍同类，属「让应用在这台 MIUI 上正常工作」的手动确认项）：
- `appops set com.timereceipt.app 10021 allow`（后台弹出界面）保留不恢复——恢复 ignore 会让退货回桌面再次被 MIUI 拦截。
- 无障碍开关、POST_NOTIFICATIONS 保留；`svc power stayon` 必须恢复 false。
- 测试产生的当日账本（1 赊账 abcdef / 2 退货 / 721s+ 消费）是真实验证记录，保留不清（清数据会连无障碍授权一起清掉）。

## 5. T7 实测结果摘要（2026-12-04，真机 f6741974）

> 集成结论：验收矩阵暴露的问题全部为**环境/系统层**（MIUI 安装确认、UiAutomation unbind、
> 中文输入法候选、HyperOS 隐藏通知按钮、MIUIOP 10021 后台弹出权限），**应用源码无需修改**；
> `app/src/main/**` 零改动，49 单测与 assembleDebug 复跑全绿。

| # | 验收项 | 结果 | 关键证据 |
|---|---|---|---|
| 1 | 首次启动引导卡 | 通过 | final-01：无障碍/通知=已完成，小米自启动/省电=请手动确认 |
| 2 | 真实触摸配置 | 通过 | 搜索候选点「知乎」+ 勾选 + 总开关；DEBUG_DUMP packages=com.zhihu.android、enabled=true；final-02 |
| 3 | 轻提醒 | 通过 | id=2001 channel=receipt_light；标题「你在 知乎 已消费 0 分钟」、正文逐字符合 §5；两按钮 PendingIntent 正确；fullscreenIntent=null；知乎保持前台；final-03 |
| 4 | 撕票链路 | 通过 | 3 字符点提交不写单（禁用态）；abcdef 提交后 receipt[0] minutes=5 due=3 note=abcdef CREDIT/OPEN_APP；graceUntil-ts=300000；通知取消；回知乎；final-04 |
| 5 | 宽限生效/复位 | 通过 | 宽限内断开 195s 新会话→通知计数 0、无新 posted；graceUntil=0 复位后再断开→提醒重现 |
| 6 | 退货链路 | 通过（见注 1/2） | refunds+1、receipts 不增、通知取消、回桌面（com.miui.home）；「refund written」日志 |
| 7 | 强提醒 30 秒自停 | 通过 | 21:54:15 posted STRONG → re-alert 1/5..5/5 间隔恰 6s → +30.0s auto-stop；通知保留；渠道 receipt_strong 声音=raw/printer、震动=[0,60,40,60,40,60,40,60,40,60]（5 组高频短震）；轻渠道=系统默认音+默认短震；final-05 |
| 8 | 今日额度文案 | 通过 | 标题「今日额度已用尽（1 分钟）」正文「再刷一分钟，账上就多 1 个单词。」逐字符合 §5；停 70s 通知持续（60s 冷却后同文案重发一次）；final-06 |
| 9 | 单笔限额文案 | 通过 | 标题「单笔已满 1 分钟 · 知乎」；正文「这 9 分钟应付 6 个单词。」与 posted 时 session=549s 自洽；优先级（额度>单笔）在第 8 项顺带验证 |
| 10 | 界面联动 | 通过 | 快照 totalSeconds=721/hourly[21]=721/赊账单 abcdef 5min due3/refunds=2；账单 Tab 12 分钟·应付 8·21 点单柱·知乎排行·本周赊账 1 退货 2·全部单据含备注 abcdef；今日 Tab 13%·赊账 1 退货 2·小票卷一致；final-07/final-08 |
| 11 | 息屏保活 | 通过 | 21:59:43 灭屏→22:09:43 唤醒：Bound 仍含时间小票、pid 15599 不变；home→知乎后通知重现（OPEN_APP 12 分钟）。wm dismiss-keyguard 本机无效（滑动锁需用户手滑），不影响事件/通知/广播断言 |
| 12 | 全程无崩溃 | 通过 | 主缓冲 FATAL EXCEPTION=0、crash 缓冲空；pid 自安装后始终 15599（无崩溃重启） |
| 13 | 跨日日结 | 未验证（需 root） | 单测覆盖：LedgerTest「跨日后今日清零且旧日期数据仍可查到」 |