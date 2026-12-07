# 局域网电视（小米电视 / Android TV）

打开 App 后先选模式：

| 入口 | 作用 |
|------|------|
| **媒体端**（默认焦点） | 浏览 Windows PC **Media Desk** 影库（视频 / 图片） |
| **网页端** | 电视显示二维码；手机扫码打开局域网页，输入网址后电视 WebView 打开该网页 |
| **检查更新** | 从安装服拉取 `lan-media-tv-meta.json` 并下载安装 |

## 1. 媒体端：PC 启动 Media Desk

PC 保持 **MediaDesk** 开机自启。服务地址默认 `192.168.31.28:8091`。

Mac 本地调试（可选）：

```bash
./host/start-host.sh
```

## 2. 网页端

电视与手机同一 Wi‑Fi。进入网页端后扫码，或在手机浏览器打开屏幕上的 `http://电视IP:8787/`，提交网址即可。

## 3. 安装与打包

```bash
./scripts/build-debug-apk.sh
./scripts/deploy-apk.sh   # 上传到工具服 /var/www/html/ios-beta/
```

APK：`dist/lan-media-tv.apk` 或 `打包留存/lan-media-tv/android/`。
