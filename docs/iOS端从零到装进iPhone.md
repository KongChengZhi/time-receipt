# iOS 端：从现在到装进 iPhone，还差哪几步

> 2026-12-10 root。现状：**iOS 端代码已编译通过**（GitHub Actions run #12 全绿），
> 但**从未在真机跑过**。这份文档把剩下的路拆成明确的步骤。

## 一 · 一个包不能两用（先说清这个）

| | Android | iOS |
| --- | --- | --- |
| 安装包格式 | `.apk` | `.ipa`（本质是 `.app` 目录的 zip） |
| 能不能装在对方设备上 | 能（debug 签名也行） | **不能**：Apple 强制要求代码签名，且 entitlement 受限 |
| 构建需要什么 | JDK + Android SDK（本机有） | **macOS + Xcode**（Windows 编不了） |
| 形态 2 现在的状态 | ✅ **APK 已发布**（Release v0.1.0-soft） | ⏳ 代码就绪，**未产出可安装包** |

★ **但代码是一份**：`kmp/` 这个 KMP 工程，同一份 commonMain 代码，
Android 编出 APK、iOS 编出 ipa。这就是选跨平台框架的全部意义 ——
**不是「一个包装两用」，是「一份代码两端各自产出」**。

## 二 · iOS 端剩下的路（四步）

### 第 1 步 · 拿到一台 Mac + 一个付费 Apple 账号

这是唯一的硬门槛。两种拿法：

| 途径 | 说明 |
| --- | --- |
| **学校 / 实验室** | 很多高校有 Mac 机房与开发者账号。**先问导师或系里** —— 导师既然期望有 iOS 端，他那边大概率有资源 |
| **教育机构年费减免** | Apple 对「accredited educational institution」提供 Developer Program fee waiver（需法人实体名义申请，个人申请不了）。入口：<https://developer.apple.com/support/fee-waiver/> |

★ **Mac 不一定要买**：云 Mac（MacStadium / AWS EC2 Mac / 阿里云 Mac 实例）按小时租，
编译与真机调试都能做。

### 第 2 步 · 注册 4 个 App ID 与 App Group

打开 <https://developer.apple.com/account/resources/identifiers/list>：

| # | Bundle ID | 类型 |
| --- | --- | --- |
| 1 | `com.timereceipt.soft.ios` | App |
| 2 | `com.timereceipt.soft.ios.ActivityMonitorExtension` | App Extension |
| 3 | `com.timereceipt.soft.ios.ShieldConfiguration` | App Extension |
| 4 | `com.timereceipt.soft.ios.ShieldAction` | App Extension |

每个都要勾两个能力：**Family Controls** + **App Groups**
（App Group 一律用 `group.com.timereceipt.soft.ios`，4 个都要加同一个组）。

★ **开发期不需要手动申请 entitlement** —— Xcode 自动签名会自动给这 4 个 App ID
启用 Family Controls 并自动请求描述文件。手动申请是**上架时**的事。

### 第 3 步 · 构建 + 装到 iPhone

在一台 Mac 上：

```bash
git clone https://github.com/KongChengZhi/time-receipt.git
cd time-receipt/kmp

# 出 iOS framework（真机用 iosArm64）
./gradlew :composeApp:linkDebugFrameworkIosArm64

cd iosApp
xcodegen generate
open TimeReceipt.xcodeproj
# Xcode 里：4 个 target 逐个选 Team（你的付费账号）+ 勾 Family Controls + App Groups
# 选真机 → Run
```

或用仓库里的脚本：

```bash
cd kmp/iosApp && ./scripts/build-ios.sh --device
```

### 第 4 步 · 跑起来，验这几个点

- [ ] 设置页能选到被管控 App（FamilyActivityPicker 弹出）
- [ ] 授权 Screen Time（系统弹窗，允许）
- [ ] 写一条计划 → 保存
- [ ] 进入被管控 App → **Shield 卡片弹出**，title/subtitle 是「时段短语 + 你的目标」
- [ ] 点「继续」→ **App 被关闭**（iOS 的语义是关闭，不是穿透）
- [ ] 点「先记一下」→ 回主 App 写计划
- [ ] **同一小时内连进 3 次 → 弹 3 次**（盾常驻语义）
- [ ] 连续划走 3 次 → 不再弹（静默期 30 分钟后自动恢复）
- [ ] 回主 App「今天」页 → 划走率有变化
- [ ] 与 Android **同一时刻同一计划** → 文案逐字相同

## 三 · ⚠️ 两个必须知道的风险

### 1. iOS 26 的 Screen Time API 有已知回归
Apple 开发者论坛有开发者报告（2026-03，多个 Radar 未修复）：

- `DeviceActivity` 阈值**不触发**
- `eventDidReachThreshold` **立即返回**
- `ApplicationToken` **随机化**（同一 App 拿到不同 token）
- 用量数据出现明显错误

→ **必须用 iOS 18/19 做交叉验证**，别只在 iOS 26 上测。
→ 这也意味着 iOS 端的数据可靠性本身就是个研究风险点，报告里要写。

### 2. iOS 侧的两个已知缺口 —— **已修（2026-12-12）**

原缺口（W-G 发现）：

- ~~`iosMain/IosSoftRuntime.kt` 调的是**无时间信息的兼容重载** → iOS 没有静默期~~
- ~~`SoftPayload.swift` 的 `SoftArming.isBlockedNow` **仍用 `entryIndexThreshold`(=2) 自己判一次**
  → iOS 上第二次进入就不弹，与 Android 不一致~~

**修完的状态**（提交 `8ddbb62`，430 例单测全绿）：

| 项 | Android | iOS |
|---|---|---|
| 划走静默期 30 分钟（到期自动恢复） | ✅ | ✅ **已对齐** |
| 进入次数 `entryIndexThreshold` 规则 | ❌ 已废除 | ❌ **已删除该分支** |
| 冷却期 10 分钟 | ✅ 抑制弹票 | ❌ **只作数据**（决策 2，见 `形态2-跨端差异与iOS物理限制.md`） |

★ iOS 上「冷却期只作数据」是**有意的取舍**，不是遗漏：
iOS 上「不弹卡」只有撤盾一条路，而盾只能整点槽位重装 →
实现 10 分钟冷却的实际效果是「每小时最多一张卡」，会把研究假设削弱掉。
iOS 的弹卡节拍 = **每次进入都弹**（决策 3）。

## 四 · 如果完全拿不到 Mac 与付费账号

那 iOS 端就**停在「代码就绪 + CI 编译通过」这个状态**：

- ✅ 代码公开、可读、可编译（GitHub Actions 的 macOS runner 上跑：模拟器构建 + **真机 SDK 未签名归档**）
- ✅ 两端判定已对齐（静默期同一套口径）
- ✅ Android 端能独立产出研究数据（还能拿到 iOS 拿不到的实时前台时长与 30 秒回访率）
- ⏳ iOS 真机行为未验证

★ **但现在有更好的选择**：把 `docs/iOS端交接-给实验室iOS同学.md` 转发给实验室的 iOS 同学，
他用自己的付费账号 + Mac 签一次、装一次、点一遍，约 30 分钟。

★ **这不影响研究结论的成立**，只是把「跨端对比」推迟。报告里如实写明限制即可。
