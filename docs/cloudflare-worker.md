# TVBox 异地网页管理：APK 主动连接 Worker

这是电视盒子主动发 HTTPS 请求的管理通道，不是转发局域网的通用隧道。无需 ADB、家里的电脑、路由器端口映射或公网 IP。第一版管理一个盒子，只开放查看状态和触发已在电视端启用的找源。网页收到“盒子已接收”表示刷新已排入盒子队列，并非第三方索引已刷新成功；实际刷新状态由后续心跳显示。

## 上线步骤

1. 准备两个由你管理的 Cloudflare 子域名，例如 `tvbox-admin.example.com` 和 `tvbox-device.example.com`。在 Zero Trust 中为 **admin** 域名的全路径创建自托管 Access 应用，只允许你选定的用户或邮箱。不要允许 Anyone、Bypass 或服务令牌。记录该应用的 AUD 和 Team domain。**device** 域名不要套网页登录；其 API 使用独立设备令牌。
2. 在 `cloudflare-worker/` 目录使用 Cloudflare 官方 Wrangler，创建一个 D1 库。复制 `wrangler.example.toml` 为 `wrangler.toml`，替换两个域名、Access issuer、AUD 和 D1 ID。保持 workers.dev 和预览入口关闭。
3. 使用授权账户生成一个随机 32 字节、64 位小写十六进制的设备令牌（例如在可信本机运行 `openssl rand -hex 32`）。不要提交、发到聊天或写进 APK；只在 Cloudflare 的加密 Secret 和电视配对页填写。按 Wrangler 的安全提示输入。

   ```sh
   npx wrangler d1 create tvbox-remote
   npx wrangler d1 execute tvbox-remote --remote --file schema.sql
   npx wrangler secret put DEVICE_TOKEN
   npx wrangler deploy
   ```

   有的 Wrangler 版本在首次添加 Secret 时会提示建立 Worker；确认名称、项目及账户正确后继续。域名前有同名 DNS 记录时不要随意替换，先确认该记录不用于其他服务。

4. 安装与原版本签名兼容的 APK。在电视「设置 → 远程管理 → Cloudflare 异地管理」输入 **device** HTTPS 地址和设备令牌。连接后可再次打开该菜单查看连接状态或断开。
5. 手机切到蜂窝网络，先验证 **admin** 域名受 Access 保护；登录后查看盒子版本和状态。在电视启用默认订阅和后台找源，长按「远程管理」选择「允许网页刷新」后，再验证网页刷新。退出盒子应用并等待至少 35 秒，验证网页变为离线且拒绝命令。

## 限制与退出

- 设备令牌只在 APK 进程内存中。进程结束或盒子重启后需要重新连接。Android 限制后台运行或休眠时可能暂停心跳；本版不承诺设备关屏或杀进程后持续在线。
- 若令牌泄露，在 Cloudflare 替换 Secret 并在电视重新配对。设备接口不接收 URL、文件和命令行，只接受有限体积的状态与回执。网页接口每次验证 Access JWT，改变状态的请求另校验网页来源。
- Worker 允许一个排队中的刷新，命令两分钟过期，不会无限重试。无需公开 9978 或 9988 端口。
- `node --test cloudflare-worker/worker.test.mjs` 使用本地 SQLite 测试完整请求路径；在该目录运行 `npm ci --ignore-scripts && npm run test:runtime` 还可使用 workerd 和 D1 模拟运行时验证完整命令链；仍需按第 5 步完成真实设备与域名联调，才能确认线上可用。

参考：[Cloudflare Access JWT 验证](https://developers.cloudflare.com/cloudflare-one/access-controls/applications/http-apps/authorization-cookie/validating-json/) · [D1 Wrangler 命令](https://developers.cloudflare.com/d1/wrangler-commands/)
