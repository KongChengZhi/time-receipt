# iOS 端交接 · 给实验室的 iOS 同学

> **这份文档假设你完全没参与过这个项目**，照着做即可，不需要问任何人。
> 全程约 30–60 分钟（其中大部分是 Xcode 首次配置签名）。

---

## 0 · 一句话

「时间小票」是一个研究用小工具：你在手机上写一句今天要做的事（比如「背完单词」），
之后每次打开被管控的 App（知乎、抖音…）时，系统会弹一张卡片提醒你。
**Android 版已经做完并在真机验证过；iOS 版代码写完了，但从来没在真机上跑过**
—— 需要借一台 Mac + 一个付费 Apple 开发者账号把它签出来、装上、验一遍。

我们**不上架 App Store**，只做研究用途的真机安装，所以**不需要走 App Store 审核**。

---

## 1 · 需要你这边有的东西

| # | 需要什么 | 备注 |
|---|---|---|
| 1 | 一台 **Mac**（macOS Sonoma 及以上） | 学校机房的 Mac、实验室的机器都行 |
| 2 | **Xcode 26+**（**这是硬要求**） | ★ Compose Multiplatform 1.11.1 的 iOS 产物引用了 **iOS 26 才有的** UIKit API（`UIView.LayoutRegion`）→ 用 Xcode 16/25 链接必然失败（`Undefined symbols for architecture arm64: _OBJC_CLASS_$_UIViewLayoutRegion`）。Xcode 16 起 Capabilities 里有 Family Controls (Development) |
| 3 | **JDK 21** | brew install openjdk@21 |
| 4 | **XcodeGen** | brew install xcodegen |
| 5 | **付费 Apple Developer Program 账号**（99 美元/年） | ★ **免费 Personal Team 拿不到 Family Controls 能力** |
| 6 | 一台 **iPhone（iOS 26+）** | ★ app 的部署目标被钉在 **iOS 26.0**（原因同上）→ 装不进 iOS 25 及更早的设备。Screen Time API 必须真机验，模拟器行为不可信 |
| 7 | 账号里有 **Family Controls + App Groups** 能力 | 见 §3.2 |

★ **第 5 条是硬门槛**，且是 Apple 的制度限制，不是实现难度问题。
开发/真机调试/TestFlight 内部测试**不需要**额外申请，直接开能力即可。

★ **第 2、6 条也是硬要求**（Xcode 26+ / iOS 26+），原因见 §6.3 ——
这一条对**研究结论**有影响，所以请务必按 §6.3 的说明记录你的设备 iOS 版本。

---

## 2 · 代码在哪

仓库：<https://github.com/KongChengZhi/time-receipt>（Public，直接 clone 即可）

iOS 相关的目录：

| 路径 | 是什么 |
|---|---|
| `kmp/iosApp/` | Xcode 工程（**由 XcodeGen 从 project.yml 生成**，不是手写的 .xcodeproj） |
| `kmp/iosApp/project.yml` | 工程定义（4 个 target、4 个 App ID、签名配置） |
| `kmp/iosApp/scripts/build-ios.sh` | 一条命令出真机包 |
| `kmp/composeApp/src/iosMain/` | 共享的 Kotlin 逻辑（判定、文案、App Group 读写） |
| `kmp/iosApp/BRIDGE.md` | Swift ↔ Kotlin 桥接契约（要改逻辑先看这个） |

---

## 3 · 操作步骤

### 3.1 clone + 装依赖

```bash
git clone https://github.com/KongChengZhi/time-receipt.git
cd time-receipt
brew install xcodegen openjdk@21
```

### 3.2 注册 4 个 App ID 与 App Group

入口：<https://developer.apple.com/account/resources/identifiers/list>

要注册 4 个（bundle id **一个字都不能改**，改了签名和代码对不上）：

| # | Bundle ID | 类型 |
|---|---|---|
| 1 | `com.timereceipt.soft.ios` | App |
| 2 | `com.timereceipt.soft.ios.ActivityMonitorExtension` | App Extension |
| 3 | `com.timereceipt.soft.ios.ShieldConfiguration` | App Extension |
| 4 | `com.timereceipt.soft.ios.ShieldAction` | App Extension |

每个 App ID 都要开两个能力：

- ✅ **Family Controls**
- ✅ **App Groups** → 加入 `group.com.timereceipt.soft.ios`（**4 个都要加同一个组**）

★ 4 个都加 App Group：主 App 和 3 个扩展靠它共享选择集合、监控计划、卡片文案、事件队列。
**漏一个 → 那个扩展读不到数据 → 拦截静默失效**（不报错，只是没反应，最难查的一种）。

### 3.3 构建

```bash
cd kmp/iosApp && ./scripts/build-ios.sh --device
```

产出：`kmp/iosApp/.devicebuild/build/Build/Products/Debug-iphoneos/TimeReceipt.app`

★ **不要手改 project.yml 里的 framework 路径**：脚本会自动生成一份真机工程副本
（`.devicebuild/`，framework 换成 arm64 真机切片）。手改会得到
`building for iOS but linking in object file built for iOS Simulator`。

### 3.4 签名（Xcode 里操作）

打开 `kmp/iosApp/.devicebuild/TimeReceipt.xcodeproj`，对 **4 个 target 逐个**：

```
TimeReceipt / ActivityMonitorExtension / ShieldConfiguration / ShieldAction
```

每个都做：

1. **Signing & Capabilities** → **Team** 选你的付费账号；
2. 勾 **Automatically manage signing**；
3. 确认 **Family Controls** 与 **App Groups**（`group.com.timereceipt.soft.ios`）都在；
4. **Bundle Identifier** 与 §3.2 的表逐字一致；
5. **Provisioning Profile** 变绿（不再是红色）→ 通过。

> 报 `Provisioning profile doesn't support the Family Controls capability`
> → 回开发者后台给**这个** App ID 勾上 Family Controls，然后重新 Manage Profiles。

### 3.5 装到 iPhone

选真机 → Run（会一并装主 App + 3 个扩展）。
或打包成 ipa 后用 **Apple Configurator 2**（Windows 上也能装）：

```bash
cd kmp/iosApp/.devicebuild/build/Build/Products/Debug-iphoneos
zip -qry TimeReceipt.ipa TimeReceipt.app
```

⚠️ iPhone 首次安装后，到「设置 → 通用 → VPN 与设备管理」里信任你的开发者证书。


---

## 4 · 第一次跑起来的操作顺序

1. 打开 App → 设置页 → **授权 Screen Time**（系统弹窗，必须允许）
2. 设置页 → 「被管控的应用」→ 用系统选择器挑几个 App
   （iOS 上 App 名字/图标由系统给，我们的 App 只能拿到不透明 token）
3. 回主 App → 「计划」页写一句今天要做的事
4. **去点开你选的那个 App** → 应该弹出系统 Shield 卡片，上面写着**你写的那句目标**

---

## 5 · 验收清单

### 5.1 装完必查

- [ ] 设置页能弹出系统选择器（FamilyActivityPicker）
- [ ] 授权流正常（系统弹窗允许后状态变成已授权）
- [ ] 主 App 与 **3 个扩展**都装上了（扩展没装 → Screen Time 完全不工作）

### 5.2 核心行为（★ 第 2 条是最关键的一条）

- [ ] 进入被管控 App → **Shield 卡片弹出**，文字 = 时段短语 + 你写的目标
- [ ] **同一小时内连续进入 3 次 → 弹 3 次卡片**（盾常驻语义，这是整个研究假设的地基）
- [ ] 点「继续」→ **被管控 App 被关闭**（iOS 没有 Android 那种「穿透到下面的 App」，
      系统只有关闭这一种放行方式）
- [ ] 连续划走 3 次 → **撤盾，之后不再弹**；**等 30 分钟后自动恢复**
      （惩罚为零，不是永久封死）
- [ ] 关掉总开关 → 撤盾
- [ ] 点「先记一下」→ **主 App 回到前台时**会跳到写计划页，决策已回流
      （★ 见 §6.1：这一步在 iOS 上是**降级**行为，不是 bug）

### 5.3 跨端一致性

- [ ] 同一小时 + 同一计划 + 同一次数 → Android 小票与 iOS 卡片文案**逐字相同**
      （两端共用同一份 Kotlin 函数）

---

## 6 · 「看起来像 bug」的现象 —— 先看这里，别急着报错

### 6.1 点「先记一下」不会**立刻**跳到写计划页

**已知降级，不是 bug。** iOS 的 ShieldActionDelegate 继承 NSObject，
**不是** NSExtensionContextProvider → 扩展里**拿不到 extensionContext**，
没法直接拉起主 App（真机 SDK 会直接报 cannot find 'extensionContext' in scope）。

现在的绕法：扩展把要打开的深链写进 App Group + 发一个 Darwin 通知，
**主 App 回到前台时**取走并打开。
→ **代价**：要等用户下次进主 App 才跳转；**但决策事件本身是立刻回流的**（记干预事件不受影响）。

### 6.2 iOS 上没有「10 分钟冷却」

Android 上刚弹过票的 10 分钟内不再弹（COOLDOWN_MS）。
**iOS 上没有这条规则** —— 因为 iOS 上「不弹卡」只有**撤盾**一条路，
而撤掉的盾**只能整点槽位重装** → 实现 10 分钟冷却的实际效果是「每小时最多一张卡」，
会把「每次进入都停一下」这个研究假设削弱掉。

所以 iOS 端：**每次进入都弹卡**，只有「连续划走达上限且仍在 30 分钟静默期内」才撤盾。
（Android 侧的 10 分钟冷却照常生效 —— 这是**已知且记录在案**的两端差异，
写报告时会说明，不影响各自内部的数据可比性。）

### 6.3 ★ iOS 端的 Screen Time 在 iOS 26 上有已知回归，而且**无法规避**

Apple 开发者论坛 2026-03 有开发者报告（多个 Radar 未修复）：
DeviceActivity 阈值不触发、eventDidReachThreshold 立即返回、
ApplicationToken 随机化、用量数据出错。

★ **原本的建议是「借一台 iOS 18/19 做交叉验证」** —— 但现在**做不到**：
app 的部署目标必须是 **iOS 26.0**（§1 第 2 条），装不进 iOS 25 及更早的设备。

→ 所以：**iOS 端采到的数据只能来自 iOS 26**，而 iOS 26 恰好是有上述回归的版本。
→ **这是 iOS 端数据可靠性的研究风险点，报告里必须如实写明**（Android 端不受影响，
  Android 上可以正常做 iOS 18/19 与 iOS 26 的交叉对比思路）。
→ 你这边**不需要**额外去借旧设备；但请在回传时**务必写清设备的 iOS 版本号**
  （设置 → 通用 → 关于本机 → iOS 版本），我们要把它记进数据说明。

---

## 7 · 需要回传给我什么

跑完之后，把下面三样东西发回来就行（截图/录屏也算）：

| # | 要什么 | 为什么 |
|---|---|---|
| 1 | §5 验收清单**逐条勾完的结果**（哪条过、哪条不过、什么现象） | 判断能不能进下一步 |
| 2 | **任何一步失败的报错原文**（Xcode 里那段红字，或终端输出） | iOS 侧代码是在 Windows 上写的，Apple target 在 Windows 上**不参与编译** → 第一次在 Mac 上编译暴露问题是预期内的，我这边立刻改 |
| 3 | 一张**进入被管控 App 后 Shield 卡片弹出的截图** | 确认文案渲染与 Android 端逐字一致 |

如果中间卡在**签名**这一步（而不是代码），也直接说卡在哪一行 —— 那是账号/描述文件的问题，
不是这个项目的问题。

---

## 8 · 出问题时的排查入口

| 现象 | 先看 |
|---|---|
| 编译报错 | `kmp/iosApp/scripts/build-ios.sh` 的终端输出 |
| Shield 完全不弹 | ① 3 个扩展装上了吗 ② Screen Time 授权了吗 ③ 选的应用在「被管控的应用」里吗 ④ App Group 4 个都加了吗 |
| 卡片弹出但文案不对 | Kotlin 侧 InterceptionContentPolicy.decide()（commonMain） |
| 想改逻辑 | 先读 `kmp/iosApp/BRIDGE.md`（Swift ↔ Kotlin 契约，唯一真源） |
| 要看真值 | App Group group.com.timereceipt.soft.ios 的 ios.soft.* 键 |

更详细的：`kmp/iosApp/RUNBOOK.md`（完整 runbook）、`kmp/iosApp/BUILD.md`（构建细节）。

---

## 9 · 一页速查

```bash
# 0. 装依赖
brew install xcodegen openjdk@21

# 1. clone
git clone https://github.com/KongChengZhi/time-receipt.git && cd time-receipt

# 2. 注册 4 个 App ID（Family Controls + App Groups: group.com.timereceipt.soft.ios）

# 3. 构建真机包
cd kmp/iosApp && ./scripts/build-ios.sh --device

# 4. Xcode 打开 kmp/iosApp/.devicebuild/TimeReceipt.xcodeproj
#    4 个 target 逐个选 Team + 勾 Family Controls + App Groups

# 5. 选真机 Run → 装到 iPhone → 授权 Screen Time → 选被管控 App → 写一句目标
#    → 点开被管控 App → 应该弹卡片
```

有问题直接找「时间小票」仓库的作者（就是发你这份文档的人）。