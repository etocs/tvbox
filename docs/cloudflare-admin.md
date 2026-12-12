# Cloudflare 域名远程管理

## 前提

- 你拥有 Cloudflare 管理的域名，且能够设置 Cloudflare Zero Trust Access。
- TVBox 已安装并运行；另有一台你控制的主机运行官方 cloudflared。
- Android 设备与连接器主机之间使用受信任的 USB 调试连接。不要为此把 ADB 或旧版 TVBox 遥控端口开放到互联网。

## 配置

1. 电视端打开「设置 → 远程管理 → 开启」。记下屏幕显示的会话配对码。需关闭时再次打开同一入口，选择「关闭会话」。
2. 在已授权的 USB 主机上将回环端口接到 Android：

   ```sh
   adb devices
   adb -s YOUR_DEVICE_SERIAL forward tcp:19988 tcp:9988
   curl --fail http://127.0.0.1:19988/
   ```

3. 在 Cloudflare Zero Trust 中先为你的管理子域名建立 Access 自托管应用，仅允许指定管理员身份。不要设为 Bypass 或 Anyone。
4. 创建命名 Tunnel，按 Cloudflare 官方指引在连接器主机上启动 cloudflared。为该子域名配置 HTTP origin `http://127.0.0.1:19988`。不要指向旧的 9978 端口，不要把 Tunnel token 写进 APK、命令记录、仓库或聊天。
5. 从另一网络访问你的管理子域名，确认未登录时被 Access 拦截。登录后进入页面，输入 TVBox 屏幕上的配对码，试用「查看状态」。如要使用刷新，需先在电视启用默认订阅和后台找源，并长按「远程管理」选择「允许网页刷新」。

关停时先在电视关闭会话，再运行 `adb -s YOUR_DEVICE_SERIAL forward --remove tcp:19988`。断开 ADB、退出 TVBox 或会话到期后不可用。此方案只面向你自己的设备，没有公网部署凭据时不能做跨网络验收。

Cloudflare 官方参考：[Cloudflare Tunnel](https://developers.cloudflare.com/cloudflare-one/networks/connectors/cloudflare-tunnel/)。
