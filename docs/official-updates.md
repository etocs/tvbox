# TVBox 官方更新

「设置 → 检查更新」固定读取 etocs/tvbox 最新正式 Release 的 `update.json`。GitHub 直连失败时，读取项目自有的 https://tvbox.2020109.xyz/update/latest.json，后者只转发同一份 GitHub 官方清单，不接受任意上游地址。原来设置的第三方更新源不会被使用。

软件只下载清单版本对应的官方 APK。网络优先尝试 GitHub 公开资源加速线路（GH-Proxy），失败或文件校验不通过则回退 GitHub。加速线路只下载 APK，不决定版本、散列或签名；下载会校验 SHA-256、包名、版本以及官方证书与已安装版本的签名一致性。不得把用户凭据或私人仓库链接发给镜像。代理能否加速取决于运营商和网络环境。

核验通过后调起 Android 系统安装界面，由用户确认。已使用当前正式签名的 1.4.0 及后续包可覆盖安装；更早的不同签名包不能覆盖。安装权限由 Android 管理。正式发版时同时递增 `versionName` 与 `versionCode`，使用原始签名并随 Release 发布 `update.json`，没有可用正式签名时不发布。
