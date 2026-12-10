# 形态 2 · iOS 端可行性重新评估（2026-12-10，root）

> 背景：用户明确 **① 4 份 family-controls entitlement 申请做不了、② Mac 做不了**。
> root 查证后重新评估，**修正了之前清单里的一处错误**，并给出四条可选路径。

## 一 · 先修正：entitlement 那件事，其实没那么难

之前清单写「4 份逐个申请、审批周期不可控、第一天就提交」——**这个说法把两件事混在了一起**。

Apple 官方文档《Configuring Family Controls》原文：

> Add the Family Controls capability to your app's target...
> **If you use automatic signing, Xcode automatically enables Family Controls for your
> App ID in Certificates, Identifiers & Profiles and requests a new provisioning
> profile for your app.**

以及：

> you can **access the entitlement through the Apple Developer Program during development**.

★ **结论（重要修正）**：
- **开发期（debug / ad-hoc / TestFlight 内测）不需要手动申请**。
  付费账号 + Xcode 自动签名 → Xcode 会**自动**给 4 个 App ID 启用 Family Controls
  并自动请求 provisioning profile。
- **需要手动逐个申请的是「上架分发（Distribution）」**：
  4 个 bundle id 各自提交，等 Apple 审批（1–3 个工作日，不保证）。
- ★ 所以「必须今天提交申请」这个说法是**错的**，那是上架阶段的事，不是「跑起来」的事。

### 真正的硬门槛只有一个
**付费 Apple Developer Program 账号（99 美元/年）**。
免费 Personal Team **拿不到** Family Controls entitlement（Apple 在
「Supported capabilities」里明确标注 Personal Team 不可用，无例外）。

→ 如果连付费账号都没有，iOS 端**在物理上无法运行**（模拟器能编译，但
AuthorizationCenter 授权流、ManagedSettings 规则生效、Shield 实际行为
全都验不了 —— 这三样正是形态 2 的核心）。

## 二 · Mac 的替代：三条路

| 方案 | 能做什么 | 做不到什么 | 成本 |
| --- | --- | --- | --- |
| **A. GitHub Actions macOS runner** | 完整构建：linkDebugFrameworkIosArm64 → xcodegen generate → xcodebuild → 出 ipa | 无法**真机调试**（连不上你的 iPhone）；Screen Time API 在模拟器上基本验不了 | 私有仓 2000 分钟/月（macOS 按 **10x** 乘数计 → 实际约 200 分钟构建时长） |
| **B. 云 Mac 租赁**（MacStadium / AWS EC2 Mac / 阿里云 Mac 实例等） | 完整构建 **+ 远程桌面连上去真机调试** | 需自己配好 Xcode 许可与网络；iPhone 要通过 USB 或网络可达 | 按小时计费，一台 Mac mini 约 0.1–0.5 美元/小时 |
| **C. 借/租一台实体 Mac** | 同上，且最省心 | 需要信任的人或线下交易 | 借；或二手 Mac mini |

★ **iPhone 本身还是要有**（Screen Time API 必须真机验，模拟器上
AuthorizationCenter / Shield 行为都不可信）。用户说「真机给我连上了」——
那台是安卓机，iOS 端还需要一台 iPhone。

## 三 · 四条可选路径（按「拿到导师假设的程度」排序）

### 路径 1 · **只做 Android，iOS 明确降级为「未来扩展」**

**做法**：形态 2 的 Android 端先完整跑起来做研究，iOS 端代码保留在
kmp/iosApp（已经写完了，静态核对通过），等有 Mac + 付费账号再编。

**代价**（必须诚实写进报告）：
- 干预强度弱：Android 是「App 已起来 → 盖一张小票」，iOS 是「App 根本没启动」。
- 所以 Android 上观察到的「划走率」会**偏低**（用户已经点进去了）。
- 样本会偏 Android 用户。

**收益**：
- 导师的核心假设（「进入时给一个停顿能否阻止停不下来」）**在 Android 上就能检验**，
  只是干预点位靠后。
- 观测指标 Android **更全**（能拿实时前台时长、能算 30 秒回访率），
  iOS 反而只有「弹了多少次/划走了多少次」。

### 路径 2 · **付费账号 + GitHub Actions（不要 Mac）**

**做法**：
1. 买 Apple Developer Program（99 美元/年）→ 这是唯一必须花的钱
2. 4 个 bundle id 在后台建好 App ID + App Group
3. GitHub Actions macOS runner 自动签名构建 → 出 ipa
4. 装到 iPhone：用 **Apple Configurator 2 for Windows**（Apple 官方工具，
   **Windows 上就能装 ipa**，不用 Xcode 也不用 Mac）
   或上传 TestFlight **内部测试**（internal testing 不需要 App Store 审核）

**代价**：99 美元 + iPhone 一台 + 需要 USB 线
**收益**：不用买 Mac，Mac 的钱省下来

必须一起做的：
- Family Controls (Development) 是 **development** entitlement，
  在付费账号下**自动可用**（见 §一）。上架时的 Distribution 申请**不阻塞测试**。
- **iOS 26 有已知的 Screen Time API 回归**：Apple 开发者论坛有开发者报告
  iOS 26 上 DeviceActivity 阈值不触发、eventDidReachThreshold 立即返回、
  ApplicationToken 随机化等问题（多个 Radar 未修复）。
  → **必须用 iOS 18/19 设备或模拟器做交叉验证**，别只在 iOS 26 上测。
  → 这也意味着：iOS 端的数据可靠性本身就是个研究风险点，报告里要写。

### 路径 3 · **iOS 端只做「不依赖 Screen Time API」的降级版**

**做法**：不用 FamilyControls / Screen Time（就不需要 entitlement、不需要付费账号），
改用 iOS 的其他机制做一个**弱干预**版本：

| 机制 | 能力 | 限制 |
| --- | --- | --- |
| **快捷指令自动化**（Shortcuts） | 「打开某 App 时 → 弹一个通知 / 回桌面」 | 通知内容固定（不能动态带用户目标）；**不能真正阻止** App 启动；用户要自己配置 |
| **本地通知 + 时间启发** | 到点提醒 | 与「进入某 App」无关，不构成拦截 |
| **Screen Time（系统自带）** | App 可以请求 openSettingsURL 跳到系统限制页 | 不是我们自己的拦截逻辑，内容不可控 |

★ **这条路拿不到核心观测指标**（划走率、回访率都没法测），
**只能做「可用性验证」，不能做「效果验证」**。
如果导师的假设是要用数据检验的，这条路不够。

### 路径 4 · **iOS 端完全不做，研究改成纯 Android + 明确写限制**

形态 2 → 形态 2-Android。研究报告里写清楚：
- 干预点位差异（App 已启动 vs 未启动）
- 因此效应量会被低估
- 后续有 Mac 时补 iOS 端做跨端验证

## 四 · root 的建议

**如果「付费账号 + 一台 iPhone」能做，但「Mac」不能做** → **走路径 2**
（GitHub Actions 构建 + Apple Configurator 2 装 ipa）。这是最省的组合。

**如果连付费账号也没有** → **走路径 1**（Android 独立做研究，iOS 代码留着），
不要为了绕开门槛去降级到路径 3（拿不到核心指标，等于白做）。

**无论走哪条，都要先做的一件事**：
把 Android 端的「进管控 App 弹小票」真机闭环验证跑完（当前卡在手机锁屏）。
★ **Android 端是唯一不依赖任何 Apple 资产的一端**，
它是这个项目现在唯一能真正跑出研究数据的一端。

## 五 · 一句话总结

- **entitlement**：我之前说错了 —— 开发期 Xcode 自动签名会自动搞定，
  不需要手动申请 4 份；只有上架才要。真正的门槛是**付费账号**。
- **Mac**：GitHub Actions 能替代构建；真机安装用 **Apple Configurator 2（Windows 版）**。
- **最省的路**：付费账号 + iPhone + GitHub Actions，不买 Mac。
- **完全做不了时**：Android 独立做研究（Android 的观测指标其实更全），
  iOS 代码保留不删，等有条件再编。
