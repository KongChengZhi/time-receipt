# iOS 端构建与运行说明（形态 2 · 软拦截）

> **一句话**：iOS 端代码在本仓库里，`git clone` 后一条命令就能构建出 ipa。
> 但要在 iPhone 上跑，**你需要一台 Mac + 一个付费 Apple ID**（原因见 §1）。

---

## 0 · 三分钟版

```bash
git clone <你的仓库地址>
cd time-receipt

# 模拟器包（不需要签名，任何 macOS 机器都行）
cd kmp/iosApp && ./scripts/build-ios.sh

# 真机包（需要签名配置，见 §4）
cd kmp/iosApp && ./scripts/build-ios.sh --device
```

没有 Mac？用 GitHub Actions：仓库里已带 `.github/workflows/ios-build.yml`，
push 后会自动在 macOS runner 上构建，产物在 Actions 页的 Artifacts 里下载。

---

## 1 · 为什么需要付费 Apple ID（不是实现问题，是 Apple 的制度）

Screen Time API（`FamilyControls` / `DeviceActivity` / `ManagedSettings`）
需要 `com.apple.developer.family-controls` entitlement。

Apple 官方《Configuring Family Controls》：

> If you use automatic signing, **Xcode automatically enables Family Controls for
> your App ID** in Certificates, Identifiers & Profiles and requests a new
> provisioning profile for your app.

- ✅ **开发期 / 真机调试 / TestFlight 内测：不需要手动申请 entitlement**，
  Xcode 自动签名会自动搞定
- ❌ **免费 Personal Team 拿不到**这个 entitlement
  （Apple「Supported capabilities」明确标注无例外）
- ⚠️ 只有**上架 App Store（Distribution）**才需要逐个提交申请、等审批
  —— **本项目不上架，所以这一条不适用**

★ 唯一的硬门槛：**付费 Apple Developer Program（99 美元/年）**。

### 省钱办法
- **学校 / 实验室**通常有 Mac 机器与开发者账号 → 直接借用
- **教育机构可申请免年费**：Apple 对「accredited educational institution」
  提供 Developer Program fee waiver（需以法人实体名义申请，个人申请不了）
  → <https://developer.apple.com/support/fee-waiver/>

---

## 2 · 前置条件

| 项 | 要求 |
| --- | --- |
| 系统 | macOS（Sonoma 及以上）。★ **模拟器包只支持 Apple Silicon**（arm64）：CMP 1.11.1 不发布 `iosX64` 变体 → framework 只有 arm64 → Intel Mac 上模拟器跑不了，**请直接走真机** |
| Xcode | ★ **26+（硬要求）**：Compose Multiplatform 1.11.1 的 iOS 产物引用了 **iOS 26 才有的** UIKit API（`UIView.LayoutRegion`）→ 用 Xcode 16/25 链接必然失败（`_OBJC_CLASS_$_UIViewLayoutRegion` 未定义）。Xcode 16 起 Capabilities 里有 `Family Controls (Development)` |
| JDK | 21 |
| XcodeGen | `brew install xcodegen` |
| Apple 账号 | 付费 Apple Developer Program |
| 一台 iPhone | ★ **iOS 26+**（部署目标被钉在 26.0 → 装不进更早的系统）。Screen Time API 必须真机验，模拟器行为不可信 |

---

## 3 · 首次配置：注册 4 个 App ID 与 App Group

入口：<https://developer.apple.com/account/resources/identifiers/list>

要注册 4 个 App ID（bundle id **一个字都不能改**）：

| # | Bundle ID | 类型 |
| --- | --- | --- |
| 1 | `com.timereceipt.soft.ios` | App |
| 2 | `com.timereceipt.soft.ios.ActivityMonitorExtension` | App Extension |
| 3 | `com.timereceipt.soft.ios.ShieldConfiguration` | App Extension |
| 4 | `com.timereceipt.soft.ios.ShieldAction` | App Extension |

每个 App ID 都要开两个能力：
- ✅ **Family Controls**
- ✅ **App Groups** → 加入 `group.com.timereceipt.soft.ios`（**4 个都要加同一个组**）

★ 4 个 App ID 都要 App Group：主 App 与 3 个扩展靠它共享选择集合、监控计划、
内容、事件队列。漏一个 → 那个扩展读不到数据 → 拦截静默失效。

---

## 4 · 签名配置（真机包）

Xcode 里 4 个 target 逐个：
**Signing & Capabilities** → 选你的 Team → 勾上 **Family Controls** + **App Groups**
（App Groups 里加入 `group.com.timereceipt.soft.ios`）→ 选 Automatically manage signing。

然后：

```bash
cd kmp/iosApp && ./scripts/build-ios.sh --device
```

产出：`kmp/iosApp/build/Build/Products/Debug-iphoneos/TimeReceipt.app`

打包成 ipa（用于 AirDrop / Apple Configurator 2 安装）：

```bash
cd kmp/iosApp/build/Build/Products/Debug-iphoneos
zip -qry TimeReceipt.ipa TimeReceipt.app
```

### 装到 iPhone（**不需要 Mac**）
- **Apple Configurator 2 for Windows**：<https://apps.apple.com/app/apple-configurator-2/id1200567417>
  （Windows 上就能把 ipa 装进 iPhone）
- 或上传 **TestFlight 内部测试**（internal testing 不需要 App Store 审核）

⚠️ iPhone 首次安装后要在「设置 → 通用 → VPN 与设备管理」里信任你的开发者证书。

---

## 5 · 跑起来之后

1. 打开 App → 设置页 → **授权 Screen Time**（系统弹窗，必须允许）
2. 设置页 → 「被管控的应用」→ 用系统选择器挑几个 App
   （iOS 上 App 图标/名称由系统给，我们的 App 只能拿到不透明 token）
3. 回主 App → 「计划」页写一句今天要做的事
4. 去点开你选的那个 App → **应该弹出系统 Shield 卡片**，上面写着
   **你写的那句目标**

---

## 6 · 验收清单

### 6.1 首次安装后必查
- [ ] 设置页能选到被管控 App（FamilyActivityPicker 正常弹出）
- [ ] 授权流正常（AuthorizationCenter 返回 granted）
- [ ] 主 App 与 3 个扩展都装上了（扩展没装 → Screen Time 完全不工作）

### 6.2 核心行为
- [ ] 进入被管控 App → **Shield 弹出**，title / subtitle 是
      **当前时段短语 + 用户自己写的目标**
- [ ] **同一小时内连续进入 3 次 → 弹 3 次卡片**（盾常驻语义，这是最关键的一条）
- [ ] 点「继续」→ **被管控 App 被关闭**（iOS 的 `.close` 语义；
      iOS 没有 Android 那种「穿透到下面的 App」）
- [ ] 点「先记一下」→ **主 App 回到前台时**跳到写计划页，决策已回流
      （★ 已知降级：扩展拿不到 `extensionContext` → 没法立刻拉起主 App，
      改为写 App Group + 主 App 回前台时消费；事件本身立刻回流）
- [ ] 连续划走 3 次 → **撤盾，静默期内（30 分钟）不再弹，到期自动恢复**（惩罚为零）
- [ ] 关掉总开关 → 撤盾

### 6.3 跨端一致性
- [ ] 同一小时 + 同一计划 + 同一次数 → Android 小票与 iOS 卡片文案**逐字相同**
      （两端共用 commonMain 的 `InterceptionContentPolicy.decide()`）

---

## 7. 已知风险（务必知道）

| 风险 | 说明 |
| --- | --- |
| **iOS 26 的 Screen Time API 回归** | Apple 开发者论坛有开发者报告（2026-03，多个 Radar 未修复）：`DeviceActivity` 阈值不触发、`eventDidReachThreshold` 立即返回、`ApplicationToken` 随机化、用量数据出错。★ **原本的建议「用 iOS 18/19 交叉验证」现在做不到** —— app 的部署目标必须是 iOS 26.0（CMP 1.11.1 的限制），装不进更早的系统 → **iOS 端数据只能采自 iOS 26**，这是必须写进报告的研究风险点 |
| **iOS 观测能力弱** | iOS 没有前台 App 检测 → 取不到实时前台时长 → 跨端只能比「弹了多少次 / 划走了多少次」 |
| **干预强度与 Android 不同** | iOS 是「App 根本没启动」，Android 是「App 已起来再盖住」 |
| **iOS 侧只在 CI 上编译过，从未在真机运行过** | 模拟器构建 + **真机 SDK 归档（未签名 .xcarchive）**已在 GitHub Actions 的 macOS runner 上跑通；但**没有签名、没装进任何 iPhone** → 第一次在 Mac 上签名/安装仍可能暴露环境问题，请把报错反馈给仓库 |

---

## 8 · 相关文档

- `BRIDGE.md` —— Swift ↔ Kotlin 桥接契约（唯一真源）
- `RUNBOOK.md` —— 更详细的构建与验收 runbook
- `../../docs/形态2-跨端差异与iOS物理限制.md` —— 两端行为差异与 root 拍板记录
- `../../docs/形态2-研究假设与观测口径.md` —— 研究口径
