# TVBox 正式 APK 自动发布
每次需要发布新 APK，修改 `app/build.gradle` 中的两个值：当前正式版为 `versionName '1.4.0'`、`versionCode 7`，所以下一个修订版可用 `1.4.1 / 8`。包名 `com.github.tvbox.osc` 和正式证书保持不变。只改代码、不提高版本号不会覆盖现有 Release。

合并到 `main` 后，Android 和 Worker 检查通过才会触发正式工作流。确认源提交仍为当前主分支、版本未发过且序号上升，再构建同一证书签名的 APK。GitHub Release 同时包含 APK、SHA-256 摘要和供应用内更新使用的 `update.json`。

## 一次性的签名配置
在此仓库的 Actions Secrets 存放 **1.4.0 所用的正式密钥**（不要新建一把）：`RELEASE_KEYSTORE_BASE64`、`RELEASE_STORE_PASSWORD`、`RELEASE_KEY_PASSWORD`。别名固定为 `TVBoxOSC`。工作流验证证书指纹与 1.4.0 相同，不读取或打印秘密，不退回测试签名。

可在 Actions 页面手动运行 **TVBox automatic signed release** 验证凭据；手动运行只签临时校验文件，不发布 APK。新版本只由完成检查的 `main` 推送触发。
