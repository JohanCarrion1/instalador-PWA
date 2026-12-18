#!/usr/bin/env bash
set -euo pipefail

installer_dir=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
brave_dir=$(dirname "$installer_dir")

gradle -p "$installer_dir" :apkkit:test :core:testDebugUnitTest :installer:stageForChromium --no-daemon

cd "$brave_dir"
pnpm install --frozen-lockfile
pnpm run init --target_os=android --target_arch=arm64
pnpm run build --target_os=android --target_arch=arm64 --target_android_output_format=apk
