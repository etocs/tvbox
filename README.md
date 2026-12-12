# TVBox

面向 Android / Android TV 的媒体配置与播放管理应用。保留 etocs/tvbox 的包名和图标，在其仓库历史上引入 gitzcs/TVBoxAPP 1.2.2 的播放器、配置和搜索功能。全新安装会加入「开放电影 · Blender」订阅并开启后台检查：目录可离线浏览，播放需联网。后台只检查内置的官方视频地址，不搜索第三方仓库；扩展找源由用户手动发起。覆盖更新不会改动已有配置或用户的开关选择。请仅使用有权访问的媒体与配置。

## 功能

- 配置地址管理、索引站编辑、手动查找、检测与本地合并（仅合并 HTTPS 的纯数据站点，不自动运行第三方插件）；可选择开启后台找源。
- 主页换源与聚合搜索去重；直播、字幕、播放历史等能力沿用上游实现。
- 支持从自选发布地址检查更新（仅 HTTPS）。安装前必须验证 SHA-256，并由 Android 按原安装签名规则确认更新。
- 应用内管理页单独绑定 `127.0.0.1:9988`。在设置中手动开启，有效期一小时，每次重新开启生成配对码；支持查看版本、源数量和刷新状态，及刷新已在电视上启用的找源。
- 原有媒体代理及文件接口仅保留在回环网卡，**不得**发布为公网服务。原来的局域网浏览器推送不开放给其他设备。

## 使用 Cloudflare 域名管理

**盒子直连方案（1.4）**：TVBox 主动连接已部署的 Cloudflare Worker，网页经 Access 登录。首次设置、功能限制和跨网络验收见 [Worker 部署说明](docs/cloudflare-worker.md)。

**有连接器主机的方案（1.3 兼容）**：

APK 内包含管理页和 API，不包含 `cloudflared`、域名或 Cloudflare 密钥。当前使用独立连接器转发，详见 [部署方式](docs/cloudflare-admin.md)。未部署 Cloudflare 之前不会自动暴露到公网。

## 构建

使用 JDK 17、Android SDK 33、Build Tools 33.0.2：

```sh
bash ./gradlew :app:testJavaDebugUnitTest :app:assembleJavaDebug
```

APK 位于 `app/build/outputs/apk/java/debug/`（ARMv7 / ARM64）。Debug 包仅供试装；如果签名与已有版本不同，Android 不允许覆盖安装。正式升级请使用原版发布签名，不要把密钥提交进源代码。CI 构建当前仓库，不自动合并上游或发布 Release。

## 来源与许可证

- 功能集成基于 [gitzcs/TVBoxAPP](https://github.com/gitzcs/TVBoxAPP/tree/49ca06a)，感谢 [q215613905/TVBoxOS](https://github.com/q215613905/TVBoxOS) 及其上游贡献者。
- 本仓库保留 [AGPL-3.0](LICENSE)，第三方库遵守各自许可证。随 APK 分发时同时提供相应版本的源码和构建方式。
