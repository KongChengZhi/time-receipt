# GitHub 公开发布 · 操作手册

> 状态：本地仓库**已就绪**（10 次提交，工作区干净，7 次提交历史已重写瘦身）。
> **只差「建远程仓 + push」这一步。**

## 一 · 你要做的（3 分钟，浏览器里点几下）

### 1. 在 GitHub 上建一个**空**仓库

打开 <https://github.com/new>：

| 字段 | 填什么 |
| --- | --- |
| Repository name | `time-receipt`（或你喜欢的名字，之后能改） |
| Description | `点开某个 App 那一瞬间，给自己一个「稍作停顿」` |
| Visibility | **Public** |
| ⚠️ 下面四个框 | **全部不要勾** |
| | ☐ Add a README file |
| | ☐ Add .gitignore |
| | ☐ Choose a license |
| | ☐ Allow people to override these settings |

★ **不要勾那四个** —— 仓库里已经有 README / .gitignore / LICENSE，
你勾了会导致首次 push 冲突（非 fast-forward）。

### 2. 把仓库地址给我，或自己 push

**方式 A（推荐，你把地址给我）**：
在仓库页面复制 HTTPS 地址（形如 `https://github.com/<你的用户名>/time-receipt.git`），
发给我，我来配置 remote 并 push。

**方式 B（你自己 push）**，在项目目录执行：

```bash
cd "D:\Minimax工作区\time-receipt"
git remote add origin https://github.com/<你的用户名>/time-receipt.git
git push -u origin main
```

★ 首次 push 会**弹出浏览器窗口**让你登录 GitHub 并授权
（这是 Git Credential Manager 的正常行为，本机已装好，**不需要装 gh CLI**）。
授权后 push 会自动继续。

## 二 · push 之后要做的

### 1. 让 GitHub Actions 跑一次 iOS 构建
仓库里有 `.github/workflows/ios-build.yml`，push 后会自动触发，
在仓库页面的 **Actions** 标签能看到结果。

★ **这一步的意义**：iOS 侧的 Kotlin 与 Swift **从未被编译器检查过**
（Windows 上 Kotlin/Native 不编译 Apple target）。
这个 workflow 用 `CODE_SIGNING_ALLOWED=NO` 出一个不签名的模拟器包，
**不需要任何 Apple 账号**，就能公开验证「iOS 端至少能编过」。
→ **这是公开仓库最该先跑通的一件事**，请确认它绿。

### 2. 发一个 Release，附两个 APK

在仓库页面 → **Releases** → **Draft a new release**：

- Tag: `v0.1.0-soft`
- 标题: `形态 2 软拦截 · 首个可运行版`
- 说明里写清：
  - 形态 2 = 软拦截 + 计划记录（Android 真机已验证）
  - iOS 端代码完整但**未在真机验证**（见 `kmp/iosApp/BUILD.md`）
  - 附上两个 APK（用 `dist/` 里的）

| 附件 | 说明 |
| --- | --- |
| `time-receipt-0.1.0-soft-debug.apk` | 形态 2（调试版，22.5 MB） |
| `time-receipt-1.0.0-release.apk` | 形态 1 修复版（18.6 MB，含负一屏/搜索框误撤浮窗的修复） |

### 3. 开一个 issue 招募 iOS 测试
标题类似「**iOS 端求一台 Mac + 付费 Apple ID 的测试**」，
正文直接引用 `docs/给导师与实验室-一句话说明.md`。

★ iOS 端是**增强不是前提** —— Android 端已经能独立产出研究数据，
但 iOS 的干预强度更强（App 根本不启动），跨端对比才有意义。

## 三 · 已完成的准备（不用你操心）

| 项 | 状态 |
| --- | --- |
| git 仓库 | 已建，分支 `main`，10 次提交，工作区干净 |
| 截图瘦身 | 371 张调试截图（508 MB）已从**历史**中彻底剔除；4 张关键截图移入 `docs/images/` 并被 README 引用 |
| LICENSE | MIT |
| CONTRIBUTING.md | 参与方式、真机差异反馈、iOS 未编译说明、明确「不做的事」 |
| README | 重构：形态 2 在前、形态 1 在后；补研究说明（观测口径 / 三个偏置 / 两端差异 / 判据）与数据隐私声明 |
| 排敏 | 已扫：无密钥、无证书、无内网地址、无个人邮箱、无本机路径（docs 里的复现命令除外） |
| .gitignore | 已排除 build / .gradle / local.properties / `*.apk` / `*.p12` / `*.mobileprovision` / `*.keystore` / shots/ |
| GitHub Actions | `.github/workflows/ios-build.yml` 已就位（macOS runner，无需 Apple 账号） |
| iOS 构建说明 | `kmp/iosApp/BUILD.md`（一条命令出 ipa + Apple Configurator 2 装机 + 验收清单） |

## 四 · 仓库体积说明

当前 `.git` 约 **170 MB**，几乎全是**三份 14.9 MB 的 Yozai 字体**：

- `app/src/main/res/font/yozai_regular.ttf`（形态 1）
- `kmp/composeApp/src/commonMain/composeResources/font/yozai_regular.ttf`（形态 2）
- `releases/1.0.0/app/src/main/res/font/yozai_regular.ttf`（1.0.0 快照）

★ 字体**不能子集化**（自由文本会 fallback 到系统字体 → 同行两种字形），
所以体积是必需的。若嫌大，两个选择：

1. `releases/1.0.0/` 不进仓库（1.0.0 的源码在 git tag 里也能取到）→ 省 17 MB
2. 用 Git LFS 存字体 → 仓库历史里只留指针，clone 更快（需要 GitHub LFS，且 clone 要额外拉 LFS）

**不着急**：170 MB 对 GitHub 公开仓库完全可接受。

## 五 · 本机推不上去时（网络 / SSL）

2026-12-12 实测：本机到 `github.com` 的路由**时通时不通**（DNS 解析到 `20.205.243.166`，
那个 IP 基本超时；而 `api.github.com` 一直正常 —— 所以「API 能调 ≠ git 能推」）。
同时 `D:/Git/etc/gitconfig` 里 `http.sslBackend=openssl`，
而当前 Git for Windows **只带 schannel 后端** → 一旦真的连上就会报
`Unsupported SSL backend 'openssl'`。

**一次性修好**（仓库级 local config，**不进版本库**）：

    git config http.sslBackend schannel
    git config credential.username KongChengZhi
    git config credential.useHttpPath false

**还是连不上时，指定能通的 GitHub IP**
（curl 实测可用：140.82.112.4 / 140.82.113.4 / 140.82.114.4 / 20.27.177.113 / 20.200.245.247）：

    git -c http.curloptResolve=github.com:443:140.82.112.4 push origin main

**push 失败不会丢提交** —— 本地提交还在，`git log` 看得见，稍后重试即可。
（2026-12-12 实测：连续 4 次失败后，第 5 次直接成功。）
