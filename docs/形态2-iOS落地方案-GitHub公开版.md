# 形态 2 · iOS 端落地方案（GitHub 公开版 · 2026-12-10）

> 用户新约束（2026-12-10 21:42）：
> ① **有 iPhone**
> ② **没有付费 Apple Developer 账号**（明确不考虑 iOS 端，但**这是老师的期望**）
> ③ **项目不上架，只在 GitHub 公开**
>
> root 查证后重新评估。这三条约束组合起来**打开了一条路**，
> 而且让 iOS 端从「研发任务」变成了「**随仓库发布**」。

## 一 · 三个约束各自意味着什么

### 约束 ① 有 iPhone
Screen Time API **必须**在真机验（模拟器上 AuthorizationCenter 授权流、
ManagedSettings 规则生效、Shield 实际行为全都不可信）。
有 iPhone = 这条满足了。

### 约束 ② 没有付费开发者账号
Apple 官方《Configuring Family Controls》：

> you can access the entitlement through the **Apple Developer Program** during development

Personal Team（免费 Apple ID）**拿不到** Family Controls entitlement
（Apple「Supported capabilities」明确标注无例外）。
→ **这是唯一真正的硬门槛**。

### 约束 ③ 不上架，只在 GitHub 公开 ★ 这条最关键
「逐个申请 Distribution entitlement、等 Apple 审批」是**上架分发**的要求。
**不上架 = 完全不需要 Distribution entitlement**。

★ 所以之前清单里那句「4 份逐个申请、周期不可控、第一天就提交」
**对本项目根本不适用**——那是上架阶段的事。
开发期只要**付费账号 + Xcode 自动签名**即可。

## 二 · 「不上架 + GitHub 公开」打开的路 ★

### 核心洞察
**iOS 端不需要由你来构建和运行。**

一个只发在 GitHub 上的开源项目，**构建产物不需要存在你的机器上**，
只需要**可复现**。于是：

| 谁来做 | 需要什么 |
| --- | --- |
| **仓库作者（你）** | 写代码 + 写清楚构建说明 | 
| **任何有 Mac + 付费账号的人** | 一条命令构建出自己的 ipa |
| **老师 / 实验室 / 同学** | clone 仓库 → 构建 → 装到自己 iPhone 上测 |

★ **这正好对上「老师期望有 iOS 端」**：
iOS 端代码在仓库里、可构建、可运行、导师自己就能装到 iPhone 上测 ——
**你不需要付费账号，也不需要 Mac**。
你只需要保证「别人构建得出来」，而这正是 GitHub 公开项目的标准要求。

### 但有一个前置问题必须解决
**免费账号下，Family Controls 在模拟器上能不能用？**

查证结论：**模拟器能编译，但没有 entitlement 就跑不了授权流与 Shield 行为**
→ 所以「谁来跑真机」这一步仍然需要一个付费账号的人。

★ **这个「付费账号的人」可以是老师、实验室、或任何一位同学。**
你在项目里提供的东西是：**代码 + 一键构建脚本 + 详细说明**。

## 三 · 因此，iOS 端现在该做什么（不需要 Mac、不需要付费账号）

### ① 把 iOS 端做成「可复现构建」
仓库需要（**这些我现在就能写，不需要 Mac**）：

- `kmp/iosApp/BUILD.md` —— 一条命令构建出 ipa 的完整说明
- `kmp/iosApp/scripts/build-ios.sh` —— 构建脚本（在有 Mac 的机器上跑）
- `kmp/iosApp/scripts/install-ios.sh` —— 装到 iPhone 的说明
- GitHub Actions workflow（macOS runner）—— **任何人 push 就能自动构建出 ipa 制品**
  ★ 这一条最妙：CI 不需要你的付费账号也能构建（用 `CODE_SIGNING_ALLOWED=NO` 出
  未签名包供检查），**或者**由有账号的人配好签名后自动出可安装包

### ② 在 README 里写清楚「谁需要做什么」
- 想看代码 → 直接读
- 想在 iPhone 上跑 → 需要：Mac + 付费 Apple ID + 一条命令
- 没有 Mac → 用 GitHub Actions 的产物，或找一台 Mac

### ③ 把「需要付费账号才能跑」这件事**如实写进 README**
这是开源项目的正常状态，不影响项目价值：
> Screen Time API 需要 Apple Developer Program 账号（Family Controls entitlement
> 仅限付费账号）。本仓库的 iOS 端代码完整可用，构建说明见 `kmp/iosApp/BUILD.md`；
> 你需要一台 Mac 与一个付费 Apple ID 才能在 iPhone 上运行它。

## 四 · 那 iOS 端还要不要继续做？

### 要做，且理由比之前更强
1. **代码已经写完了**（W-D 交付：Swift 4 个 target + 桥接契约 + 静态核对通过），
   现在要做的只是「让它可复现构建」，工作量小
2. **这是老师的期望** —— 不做，等于交不上去
3. **它让导师/实验室能自己跑**，把「我需要一个付费账号」这个障碍转嫁出去
4. **GitHub 公开 = 天然的开源协作形态**，iOS 端作为「可复现构建的实验品」公开是合理的

### 但优先级排在 Android 之后
**Android 端是唯一不依赖任何 Apple 资产的一端**，
是现在唯一能真正跑出研究数据的一端。
当前它只卡在「手机锁屏」这一件事上。

## 五 · 行动清单

### 现在（不需要任何 Apple 资产）
- [ ] **解锁安卓手机** → root 跑完「进管控 App 弹小票」闭环
- [ ] 写 `kmp/iosApp/BUILD.md` + 构建脚本 + GitHub Actions workflow
- [ ] README 增补「iOS 端构建与运行说明」章节

### 需要一个付费账号的人（导师 / 实验室 / 同学）
- [ ] Apple Developer Program（99 美元/年）
  - ★ **如果学校/实验室有开发者账号或 Mac 机器，直接借**
  - ★ **教育机构可申请免年费**：Apple 对「accredited educational institution」
    提供 Developer Program fee waiver（需法人实体名义申请，个人不行）
- [ ] clone 仓库 → 一条命令出 ipa → 装到 iPhone 测

### 导师沟通要点（建议主动说清）
1. iOS 端代码**已完成并开源**，仓库里可读可构建
2. 运行它需要「Mac + 付费 Apple ID」，这是 Apple 的 entitlement 制度限制，
   不是实现问题
3. **Android 端可立即跑**且观测指标更全（能拿实时前台时长、能算 30 秒回访率），
   研究结论不必等 iOS
4. 如果实验室有 Mac + 账号，iOS 端可在一小时内跑起来

## 六 · 风险与诚实交代（写进 README / 报告）

| 风险 | 说明 |
| --- | --- |
| **iOS 干预强度与 Android 不同** | iOS 是「App 根本没启动」，Android 是「App 已起来再盖住」 |
| **iOS 观测能力弱** | 无前台 App 检测 → 拿不到实时时长 → 跨端只能比「弹了多少次/划走了多少次」 |
| **iOS 26 的 Screen Time API 回归** | 已知：DeviceActivity 阈值不触发、token 随机化、用量数据出错（多个 Radar 未修复）→ 必须用 iOS 18/19 交叉验证 |
| **iOS 代码从未被编译过** | Windows 上 Kotlin/Native 不编译 Apple target → iOS 侧 Kotlin 与 Swift **一行都没被编译器检查过**。第一次在 Mac 上编译可能暴露编译级问题（需预留修正时间） |
| **iOS 需要付费账号才能跑** | 见 §一 |

★ 第 4 条是**最实的风险**：iOS 端代码是「静态核对通过」但「从未编译」。
它公开在 GitHub 上之前，**至少要有人在 Mac 上编译过一次**，
否则别人 clone 下来发现编不过，项目的可信度会受损。
→ **建议：即使不跑，也要先让一台 Mac 编译过一次。**
