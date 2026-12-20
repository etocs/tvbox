# TVBox HarmonyOS 原生迁移（MVP）

本目录是 TVBox 的 HarmonyOS NEXT 原生迁移骨架，使用 Stage 模型、ArkTS 与 ArkUI，不依赖 Android APK 兼容层。当前分支优先交付可维护的原生 UI 与核心交互，保持 Android 版的媒体源数据模型，同时将播放器、网络、存储和系统能力拆成可替换服务。

## 当前已实现

- 原生 ArkUI 首页、推荐卡片、搜索输入、源管理入口、播放入口和设置入口
- 源配置模型与本地示例源列表
- 关键词搜索与结果卡片
- 源状态、最近播放、流畅优先等设置展示
- 明确的 Service 边界，便于接入 http、Preferences/关系数据库和 AVPlayer

## 还需要在 DevEco Studio 中接入

- @ohos.net.http：HTTPS 源请求、超时、重试和取消
- @ohos.multimedia.media.AVPlayer：播放页与播放状态
- Preferences/关系数据库：用户源、历史和设置持久化
- ArkTS NAPI/HSP：需要时替换 QuickJS、FFmpeg、DLNA 等 Android 专属依赖
- HarmonyOS 签名证书、Profile、AppGallery Connect 应用信息

## 构建

使用 DevEco Studio 打开 harmony/，安装与项目匹配的 HarmonyOS SDK，然后从 Build 菜单执行 Build Hap(s)/App(s)。

本次环境没有 DevEco Studio 与 HarmonyOS SDK，因此未声称完成 HAP 编译、真机播放验证或开发者中心上传审核。Android APK 签名不能复用于 HarmonyOS 原生 HAP。
