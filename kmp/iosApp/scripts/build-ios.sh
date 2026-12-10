#!/usr/bin/env bash
#
# 时间小票 · iOS 构建脚本（macOS）
#
# 用法：
#   ./scripts/build-ios.sh                 # 模拟器包（不需要签名，适合 CI）
#   ./scripts/build-ios.sh --device        # 真机包（需要签名配置）
#
# 前置：Xcode 15+、JDK 21、xcodegen（brew install xcodegen）
#
# ★ 本脚本在 Windows 上不可运行（Kotlin/Native 的 Apple target 仅 macOS host）。
#
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
IOS_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
KMP_DIR="$(cd "$IOS_DIR/.." && pwd)"
REPO_DIR="$(cd "$KMP_DIR/.." && pwd)"

DEVICE=0
if [[ "${1:-}" == "--device" ]]; then DEVICE=1; fi

echo "==> [1/4] 生成 Compose framework"
cd "$KMP_DIR"
if [[ $DEVICE -eq 1 ]]; then
    ./gradlew :composeApp:linkDebugFrameworkIosArm64
    FRAMEWORK_DIR="$KMP_DIR/composeApp/build/bin/iosArm64/debugFramework"
    FRAMEWORK_NAME="iosArm64"
else
    ./gradlew :composeApp:linkDebugFrameworkIosSimulatorArm64
    FRAMEWORK_DIR="$KMP_DIR/composeApp/build/bin/iosSimulatorArm64/debugFramework"
    FRAMEWORK_NAME="iosSimulatorArm64"
fi

if [[ ! -d "$FRAMEWORK_DIR/ComposeApp.framework" ]]; then
    echo "ERROR: framework 未生成：$FRAMEWORK_DIR/ComposeApp.framework"
    exit 1
fi

echo "==> [2/4] 生成 Xcode 工程"
cd "$IOS_DIR"
if ! command -v xcodegen >/dev/null 2>&1; then
    echo "ERROR: 缺少 xcodegen。安装：brew install xcodegen"
    exit 1
fi
xcodegen generate

echo "==> [3/4] 构建"
if [[ $DEVICE -eq 1 ]]; then
    DESTINATION='generic/platform=iOS'
else
    DESTINATION='generic/platform=iOS Simulator'
fi

if [[ $DEVICE -eq 1 ]]; then
    # 真机包需要签名配置（见 BUILD.md §签名）
    xcodebuild build \
        -project TimeReceipt.xcodeproj \
        -scheme TimeReceipt \
        -configuration Debug \
        -destination "$DESTINATION" \
        -derivedDataPath "$IOS_DIR/build" \
        | tee "$IOS_DIR/build.log"
else
    # 模拟器包不签名，适合 CI
    xcodebuild build \
        -project TimeReceipt.xcodeproj \
        -scheme TimeReceipt \
        -configuration Debug \
        -destination "$DESTINATION" \
        -derivedDataPath "$IOS_DIR/build" \
        CODE_SIGNING_ALLOWED=NO \
        | tee "$IOS_DIR/build.log"
fi

echo "==> [4/4] 产出位置"
APP_PATH="$(find "$IOS_DIR/build/Build/Products" -name 'TimeReceipt.app' -maxdepth 3 | head -1)"
if [[ -z "$APP_PATH" ]]; then
    echo "ERROR: 没找到 TimeReceipt.app，请看 $IOS_DIR/build.log"
    exit 1
fi
echo "构建完成：$APP_PATH"
echo "打包 ipa（真机分发用）："
echo "  cd '$IOS_DIR/build/Build/Products/Debug-iphoneos' && zip -qry TimeReceipt.ipa TimeReceipt.app"
