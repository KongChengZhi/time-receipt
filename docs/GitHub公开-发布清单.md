# GitHub 公开发布清单（形态 2）

> 2026-12-10 root。项目**目前还不是 git 仓库**（`git rev-parse` 报
> `not a git repository`），本机也**没装 gh CLI**。
> 以下步骤需要你决定仓库名与是否公开后执行。

## 一 · 必须先处理的三件事（否则公开出去会出事）

### 1 · 初始化 git 仓库
```bash
cd D:\Minimax工作区\time-receipt
git init
git add -A
git commit -m "feat: 形态 2 软拦截（KMP 跨平台）+ 形态 1 修复版"
```

### 2 · ⚠️ 排掉不能进仓库的东西
**当前工程里混着不该公开的内容**，公开前必须处理：

| 内容 | 位置 | 处理 |
| --- | --- | --- |
| **构建产物** | `app/build/`、`kmp/composeApp/build/`、`tmp/` | 加 `.gitignore`（见下） |
| **APK 成品** | `dist/*.apk`、`app/build/outputs/` | 同上（要发就单独走 Release） |
| **真机截图** | `shots/` | 决定：公开（研究材料有用）还是排除 |
| **本地诊断脚本** | `C:\tmp\tr-*`（不在仓库内） | 无需处理 |
| **Gradle 缓存** | `.gradle/` | 忽略 |
| **IDE 配置** | `.idea/`、`*.iml`、`local.properties` | 忽略（`local.properties` 含本机 SDK 路径） |

建议的 `.gitignore`（仓库根）：

```
# 构建产物
build/
.gradle/
local.properties
*.iml
.idea/

# APK
dist/
*.apk

# 本机临时构建槽（root 的隔离构建目录）
tmp/

# 签名与证书（★ 绝不能进仓库）
*.p12
*.mobileprovision
*.cer
*.keystore
*.jks
```

⚠️ **`*.keystore` / `*.p12` / `*.mobileprovision` 必须在 ignore 里** ——
Apple 证书与描述文件泄露等于把账号交出去。

### 3 · 决定哪些截图进仓库
`shots/` 里有 1.0.0 与形态 2 的真机截图。公开项目里这些是**研究材料**
（能证明「真的跑起来」），建议**保留形态 2 的**、删掉 1.0.0 调试过程的
（`w2-*` / `emu-*` 那一堆）。
★ 删除操作由 root 执行（`mavis-trash.cmd`，进回收站可恢复）。

## 二 · 仓库信息

| 项 | 值 |
| --- | --- |
| 建议仓库名 | `time-receipt` 或 `time-receipt-soft-intercept` |
| 可见性 | **Public**（你说的「只在 GitHub 公开」） |
| 描述 | 「时间小票 · 停顿 —— 进入被管控应用时弹一张写着你自己目标的小票」 |
| 许可证 | 建议 **MIT**（或 AGPL-3.0，若希望衍生作品也公开） |
| Topics | `android` `ios` `kotlin-multiplatform` `compose-multiplatform` `digital-wellbeing` `screen-time` `accessibility` |

## 三 · 公开前必须补的东西

### 1 · README 顶部的定位说明
现在的 README 开头写的是形态 1（「你每多刷一分钟手机，账上就多欠一份…」）。
公开仓库的读者第一眼看到的是这个 → **建议在 README 最上面加一段**
说明「本仓库有两个形态：已发布的形态 1（1.0.0）与开发中的形态 2（软拦截）」，
并把形态 2 放前面（那是当前方向）。
（root 已加了一节「形态 2 · 软拦截」，但**位置在形态 1 之后**，建议再调一下顺序。）

### 2 · 研究说明
既然是给导师看的项目，建议加一份 `docs/研究说明.md` 或在 README 里放一节：
- 研究问题与假设
- 观测口径（划走率 / 30 秒回访率）
- **已知偏置**（自选偏置 / 新鲜感效应 / 霍桑效应）
- 两端干预强度差异（iOS 拦在启动前 vs Android 盖在上面）
- ⚠️ iOS 26 的 Screen Time API 回归（数据可靠性风险）

已有的素材：`docs/形态2-研究假设与观测口径.md`（可直接改写成对外版）。

### 3 · 数据与隐私声明
形态 2 的数据**全部在本地**（SharedPreferences / App Group），不联网、不上传。
公开项目里要把这条写清楚 —— 对数字健康类项目这是**第一位的信任前提**。

## 四 · GitHub Actions（已就位）

`.github/workflows/ios-build.yml` 已写好：
- push 到 main 或手动触发 → 在 `macos-15` runner 上构建 iOS 模拟器包
- **不需要任何 Apple 账号**（`CODE_SIGNING_ALLOWED=NO`）
- 产物作为 Artifact 可下载
- 构建日志也会归档（失败时能直接看到报错）

★ **这一条的价值**：它让 iOS 端「有没有编译过」变成**公开可验证**的事 ——
任何人（包括导师）都能看到构建结果，而不需要你有一台 Mac。

⚠️ **注意**：GitHub 的 macOS runner 对私有仓库按 **10x** 分钟乘数计费
（2000 分钟/月 ≈ 200 分钟构建时长），公开仓库则免费。

## 五 · 发布后的动作

1. 建 Release，附上：
   - 形态 1 的 APK（`dist/time-receipt-1.0.0-release.apk`）
   - 形态 2 的 debug APK（`dist/time-receipt-0.1.0-soft-debug.apk`）
   - ⚠️ **形态 2 标 experimental**，并写明「真机拦截闭环尚待验证」
2. 开 Issues，贴上 `docs/形态2-验收记录-20261210.md` 里的未验证项，
   邀请有 Mac 的人帮忙跑 iOS 端
3. ⚠️ **在 README 里明确写出 iOS 端「从未被编译过」** ——
   现在是 Windows 环境，Apple target 不参与编译。
   诚实标注比被人发现后解释要好得多。

## 六 · 一句话行动清单

```
1. git init + .gitignore（含证书类文件）
2. README 顶部加「两个形态」的说明，把形态 2 放前面
3. 加「研究说明」与「数据隐私」两节
4. 清理 shots/（保留形态 2 的）
5. push 到 GitHub（Public）
6. 触发一次 iOS Actions，看编译结果
7. 发 Release，附两个 APK
8. 提 Issue 招募有 Mac 的人跑 iOS 端
```
