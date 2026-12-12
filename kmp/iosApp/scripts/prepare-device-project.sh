#!/usr/bin/env bash
#
# 时间小票 · 生成「真机工程副本」（iOS）
#
# 用法：
#   ./scripts/prepare-device-project.sh <framework_slice>
#
# 例：
#   ./scripts/prepare-device-project.sh iosArm64/releaseFramework    # CI 归档用
#   ./scripts/prepare-device-project.sh iosArm64/debugFramework      # 本地真机调试用
#
# ★ 为什么需要它（2026-12-12）：
#   kmp/iosApp/project.yml 里 ComposeApp.framework 的路径**写死**为模拟器切片：
#       ../composeApp/build/bin/iosSimulatorArm64/debugFramework/ComposeApp.framework
#   拿它做真机构建（xcodebuild -destination 'generic/platform=iOS'）会在链接期报：
#       building for iOS but linking in object file built for iOS Simulator
#   → 真机包和 CI 归档都会挂。
#
# ★ 做法：把源码目录**同步**一份到 .devicebuild/，用 sed **只改 framework 路径**，
#   在副本里生成一份独立的 Xcode 工程。
#   不用环境变量、不拆两份 spec → 不依赖 XcodeGen 的未验证特性；
#   不用 FRAMEWORK_SEARCH_PATHS → 保留已验证过的 project.yml 结构（静态 framework + embed: false）。
#
# ★ 本脚本在 Windows 上不可运行（Kotlin/Native 的 Apple target 仅 macOS host）。
#
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
IOS_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
DEV_DIR="$IOS_DIR/.devicebuild"

SLICE="${1:-}"
if [[ -z "$SLICE" ]]; then
    echo "用法: $0 <framework_slice>   例: $0 iosArm64/releaseFramework"
    exit 2
fi

echo "==> 同步源码到真机工程副本：$DEV_DIR"
mkdir -p "$DEV_DIR"
for d in TimeReceipt Shared ActivityMonitorExtension ShieldConfiguration ShieldAction; do
    mkdir -p "$DEV_DIR/$d"
    if command -v rsync >/dev/null 2>&1; then
        # --delete：源目录里删掉的文件，副本里也删掉（否则残留 .swift 会编译失败）
        rsync -a --delete "$IOS_DIR/$d/" "$DEV_DIR/$d/"
    else
        cp -R "$IOS_DIR/$d/." "$DEV_DIR/$d/"
        echo "  (未找到 rsync，用 cp -R；请自行确认副本里没有多余文件)"
    fi
done

echo "==> 改写 framework 路径 → $SLICE"
sed "s|\\.\\./composeApp/build/bin/iosSimulatorArm64/debugFramework|../../composeApp/build/bin/$SLICE|" \
    "$IOS_DIR/project.yml" > "$DEV_DIR/project.yml"

echo "==> 真机工程 spec 已生成：$DEV_DIR/project.yml"
grep -n 'ComposeApp.framework' "$DEV_DIR/project.yml"
