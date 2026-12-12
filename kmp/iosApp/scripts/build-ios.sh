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

DEVICE=0
if [[ "${1:-}" == "--device" ]]; then DEVICE=1; fi

echo "==> [1/4] 生成 Compose framework"
cd "$KMP_DIR"
if [[ $DEVICE -eq 1 ]]; then
    ./gradlew :composeApp:linkDebugFrameworkIosArm64
    FRAMEWORK_DIR="$KMP_DIR/composeApp/build/bin/iosArm64/debugFramework"
    SLICE="iosArm64/debugFramework"
else
    ./gradlew :composeApp:linkDebugFrameworkIosSimulatorArm64
    FRAMEWORK_DIR="$KMP_DIR/composeApp/build/bin/iosSimulatorArm64/debugFramework"
    SLICE="iosSimulatorArm64/debugFramework"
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

if [[ $DEVICE -eq 1 ]]; then
    # ★ 真机工程必须是**独立副本**：project.yml 里 framework 路径写死的是模拟器切片，
    #   直接拿去真机构建会在链接期报
    #   "building for iOS but linking in object file built for iOS Simulator"。
    "$SCRIPT_DIR/prepare-device-project.sh" "$SLICE"
    PROJECT_DIR="$IOS_DIR/.devicebuild"
    ( cd "$PROJECT_DIR" && xcodegen generate )
else
    xcodegen generate
    PROJECT_DIR="$IOS_DIR"
fi

echo "==> [3/4] 构建"
if [[ $DEVICE -eq 1 ]]; then
    DESTINATION='generic/platform=iOS'
else
    DESTINATION='generic/platform=iOS Simulator'
fi

BUILD_DIR="$PROJECT_DIR/build"
mkdir -p "$BUILD_DIR"
if [[ $DEVICE -eq 1 ]]; then
    # 真机包需要签名配置（见 BUILD.md §签名）
    xcodebuild build \
        -project "$PROJECT_DIR/TimeReceipt.xcodeproj" \
        -scheme TimeReceipt \
        -configuration Debug \
        -destination "$DESTINATION" \
        -derivedDataPath "$BUILD_DIR" \
        | tee "$BUILD_DIR/build.log"
else
    # 模拟器包不签名，适合 CI
    xcodebuild build \
        -project "$PROJECT_DIR/TimeReceipt.xcodeproj" \
        -scheme TimeReceipt \
        -configuration Debug \
        -destination "$DESTINATION" \
        -derivedDataPath "$BUILD_DIR" \
        CODE_SIGNING_ALLOWED=NO \
        | tee "$BUILD_DIR/build.log"
fi

echo "==> [4/4] 产出位置"
APP_PATH="$(find "$BUILD_DIR/Build/Products" -name 'TimeReceipt.app' -maxdepth 3 | head -1)"
if [[ -z "$APP_PATH" ]]; then
    echo "ERROR: 没找到 TimeReceipt.app，请看 $BUILD_DIR/build.log"
    exit 1
fi
echo "构建完成：$APP_PATH"
if [[ $DEVICE -eq 1 ]]; then
    echo "打包 ipa（真机分发用）："
    echo "  cd '$BUILD_DIR/Build/Products/Debug-iphoneos' && zip -qry TimeReceipt.ipa TimeReceipt.app"
else
    echo "  （模拟器包不能装真机；要真机包请用 --device）"
fi
