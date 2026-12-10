# 形态 2 · iOS 开发账号准备清单

> 2026-12-10 root（**当日已修正**：见文末「重要修正」）。
> 形态 2 的 iOS 端**没有这道闸门就一行代码都跑不起来**。

## 0 · 重要修正（2026-12-10 晚）

⚠️ **本文件原先说「4 份 entitlement 必须逐个申请、审批周期不可控、第一天就提交」——
这个说法把「上架分发」和「开发测试」混在一起了，是错的。**

Apple 官方《Configuring Family Controls》原文：

> If you use automatic signing, **Xcode automatically enables Family Controls for your
> App ID** in Certificates, Identifiers & Profiles and **requests a new provisioning
> profile** for your app.

以及：

> you can **access the entitlement through the Apple Developer Program during development**.

### 更正后的准确说法

| 阶段 | 要不要手动申请 entitlement |
| --- | --- |
| **开发 / 真机调试 / TestFlight 内测** | **不用**。付费账号 + Xcode 自动签名 → Xcode 自动给 4 个 App ID 启用 Family Controls 并自动请求 provisioning profile |
| **上架 App Store（Distribution）** | **要**。4 个 bundle id 逐个提交，等 Apple 审批（1–3 个工作日，不保证） |

★ **所以「今天就提交 4 份申请」是上架阶段的事，不阻塞「跑起来」。**
真正必须先解决的只有一件事：**付费 Apple Developer Program 账号（99 美元/年）**。
免费 Personal Team 拿不到 Family Controls entitlement（Apple 明确标注无例外）。

## 1 · 四个 App ID（bundle id 已定版，别再改）

| # | 用途 | Bundle ID |
| --- | --- | --- |
| 1 | 主 App | `com.timereceipt.soft.ios` |
| 2 | 设备活动监控扩展 | `com.timereceipt.soft.ios.ActivityMonitorExtension` |
| 3 | 屏蔽配置扩展 | `com.timereceipt.soft.ios.ShieldConfiguration` |
| 4 | 屏蔽动作扩展 | `com.timereceipt.soft.ios.ShieldAction` |

共用 App Group：`group.com.timereceipt.soft.ios`
（App Group 要在后台单独建，并注册到 4 个 target 的 Capabilities）

## 2 · 操作顺序（开发测试版）

1. 登录 [developer.apple.com](https://developer.apple.com/account) → **Membership** 确认是**付费**账号
2. **Identifiers** → 注册 4 个 App ID（Explicit），Bundle ID 照上表逐字填
3. **Groups** → 注册 App Group `group.com.timereceipt.soft.ios`
4. Xcode 里 4 个 target 的 Signing & Capabilities 勾上 **Family Controls** + **App Groups**
   → **Xcode 自动签名会自动完成 entitlement 与 provisioning profile**（不用手动申请）
5. 上架前再走 Distribution 申请流程

## 3 · 没有 Mac 怎么办（用户明确「Mac 做不了」）

- **构建**：GitHub Actions 的 `macos-15` runner（私有仓 2000 分钟/月，macOS 按 10x 乘数计）
- **装到 iPhone**：**Apple Configurator 2 for Windows**（Apple 官方工具，Windows 上装 ipa）
  或上传 **TestFlight 内部测试**（internal testing 不需要 App Store 审核）
- **仍需要**：一台 iPhone（Screen Time API 必须真机验，模拟器行为不可信）

详见 `docs/形态2-iOS可行性重新评估.md`。

## 4 · 现状（root 实测）

- 本机 **Windows** → Kotlin/Native 的 Apple target 只支持 macOS host，**本机编不了**
- `kmp/iosApp/` 的 4 个 target、entitlements、Info.plist、XcodeGen `project.yml`
  已改造完成（bundle id 与 App Group 已统一为形态 2 的新值）
- **静态核对已做**（协议方法数两端一致、Shield 内容来源、bundle id 无残留）
- **未验证**：iOS 编译 / 签名 / 真机 / Screen Time 实际行为 —— 全部**未验证（无 Mac）**

## 5 · ⚠️ iOS 26 的 Screen Time API 回归（必须知道）

Apple 开发者论坛有开发者报告（2026-03，多个 Radar 未修复）：

- `DeviceActivity` 阈值**不触发**
- `eventDidReachThreshold` **立即返回**
- `ApplicationToken` **随机化**（同一 App 拿到不同 token）
- Screen Time 用量数据出现明显错误

→ **必须用 iOS 18/19 设备或模拟器做交叉验证**，别只在 iOS 26 上测。
→ 这也意味着 iOS 端的数据可靠性本身是个研究风险点，报告里要写明。

## 6 · 拿到 Mac 之后的验收清单

1. `cd kmp && ./gradlew :composeApp:linkDebugFrameworkIosArm64`（真机）
   或 `:composeApp:linkDebugFrameworkIosSimulatorArm64`（模拟器）
2. `cd kmp/iosApp && xcodegen generate`
3. Xcode 打开 → 4 个 target 逐个配 Team + Family Controls + App Groups
4. 模拟器先跑通（Screen Time API 在模拟器上功能受限，**真机才是有效验收环境**）
5. 真机验收：
   - [ ] 设置页能选到被管控 App（FamilyActivityPicker）
   - [ ] 进入被管控 App 时 **Shield 弹出**，title / subtitle 是**当前时段短语 + 用户自己写的目标**
   - [ ] 同一小时内连续进入 3 次 → **弹 3 次**（盾常驻语义，核心验收点）
   - [ ] 点「继续」→ **App 被关闭**（iOS 的 `.close` 语义，无法像 Android 那样穿透）
   - [ ] 点「先记一下」→ 决策回流到 Kotlin，App 里能看到本次干预记录
   - [ ] 连续划走 3 次 → **撤盾，不再弹**
   - [ ] Android 与 iOS 的弹窗文案**由同一套 Kotlin 决策算出**（对照同一时刻的 hourOfDay + 目标）
6. 记录 **iOS 端干预数据口径**（重要）：
   iOS **没有前台 App 检测** → 取不到实时前台时长 →
   跨端能比的只有「弹了多少次 / 划走了多少次」。
   → 写论文/报告时不要把两端的指标混着比。
