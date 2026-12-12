# TVBox 正式 APK 自动发布
每次需要发布新 APK，修改 `app/build.gradle` 中的两个值：新签名系列从 `1.4.2 / versionCode 9` 开始，后续修订版逐次提高两个值。包名 `com.github.tvbox.osc` 和正式证书保持不变。只改代码、不提高版本号不会覆盖现有 Release。

合并到 `main` 后，Android 和 Worker 检查通过才会触发正式工作流。确认源提交仍为当前主分支、版本未发过且序号上升，再构建同一证书签名的 APK。GitHub Release 同时包含 APK、SHA-256 摘要和供应用内更新使用的 `update.json`。

## 一次性的签名配置
在此仓库的 Actions Secrets 存放 **1.4.2 起使用的固定正式密钥**（不要再另建一把）：`RELEASE_KEYSTORE_BASE64`、`RELEASE_STORE_PASSWORD`、`RELEASE_KEY_PASSWORD`。别名固定为 `TVBoxOSC`。工作流验证证书指纹与固定值相同，不读取或打印秘密，不退回测试签名。

可在 Actions 页面手动运行 **TVBox automatic signed release** 验证凭据；手动运行只签临时校验文件，不发布 APK。新版本只由完成检查的 `main` 推送触发。

历史 1.4.0 工作流仅核对旧版提交与校验值，不会读取当前签名凭据、重新打包或重新发布旧版。正常发版继续用主分支上的自动正式签名工作流。

进入主分支的 App/Worker 运行代码变更必须同时递增版本号和 versionCode。CI 提前拦截漏改版本的代码，避免误以为“合并成功”就一定生成了 APK；只改文档或测试无需发布。已通过检查且版本号递增的主分支代码仍由 GitHub Actions 自动正式签名和发布，无需手工上传。
