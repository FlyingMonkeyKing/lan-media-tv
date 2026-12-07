#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
DIST="$ROOT/dist"
GRADLE="$ROOT/android/app/build.gradle.kts"
APK_NAME="lan-media-tv.apk"
META_NAME="lan-media-tv-meta.json"
REMOTE_HOST="${LAN_MEDIA_TV_DEPLOY_HOST:-swingbook-old}"
REMOTE_DIR="${LAN_MEDIA_TV_DEPLOY_DIR:-/var/www/html/ios-beta}"
PUBLIC_BASE="${LAN_MEDIA_TV_PUBLIC_BASE:-https://swingbook.cn/ios-beta}"

APK="${DIST}/${APK_NAME}"
if [[ ! -f "$APK" ]]; then
  echo "Missing $APK — run ./scripts/build-debug-apk.sh first" >&2
  exit 1
fi

VER="$(grep versionName "$GRADLE" | head -1 | sed -E 's/.*"([^"]+)".*/\1/')"
VC="$(grep 'versionCode' "$GRADLE" | head -1 | sed -E 's/.*versionCode[[:space:]]*=[[:space:]]*([0-9]+).*/\1/')"
BUILT_AT="$(date '+%Y-%m-%d %H:%M:%S %z')"

cat > "${DIST}/${META_NAME}" <<EOF
{
  "available": true,
  "version": "${VER}",
  "versionCode": ${VC},
  "builtAt": "${BUILT_AT}",
  "packageId": "com.yunswing.lanmedia",
  "apkUrl": "${PUBLIC_BASE}/${APK_NAME}",
  "changeNotes": [
    "退出确认框可用左右键切换取消/退出",
    "访问电脑顶栏返回/刷新/设置可用遥控左右选择",
    "网页浏览时返回键只在浏览器内后退，不再直接退回上一级"
  ]
}
EOF

echo "→ Upload ${APK_NAME} + ${META_NAME} → ${REMOTE_HOST}:${REMOTE_DIR}"
ssh "${REMOTE_HOST}" "mkdir -p '${REMOTE_DIR}'"
scp "${APK}" "${DIST}/${META_NAME}" "${REMOTE_HOST}:${REMOTE_DIR}/"

# App 内更新地址走 https://swingbook.cn/ios-beta/（生产机镜像）；工具服仍保留一份
PROD_HOST="${LAN_MEDIA_TV_PROD_HOST:-swingbook-prod}"
PROD_DIR="${LAN_MEDIA_TV_PROD_DIR:-/var/www/html/ios-beta}"
echo "→ Mirror → ${PROD_HOST}:${PROD_DIR}"
ssh "${PROD_HOST}" "mkdir -p '${PROD_DIR}'"
scp "${APK}" "${DIST}/${META_NAME}" "${PROD_HOST}:${PROD_DIR}/"

echo "✓ ${PUBLIC_BASE}/${APK_NAME}"
echo "✓ ${PUBLIC_BASE}/${META_NAME}"
echo "✓ http://1.116.121.227/ios-beta/${APK_NAME}"