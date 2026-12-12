# TVBox 统一网页配对
打开 TVBox「设置 → 远程管理 → 统一网页配对」，用手机扫码或打开 https://tvbox.2020109.xyz 输入配对码，点击绑定。网页显示最近联络时间、当前在线状态、片源数量和刷新回执。每个浏览器当前绑定一台电视；更多电视可以使用独立的浏览器配置。电视必须运行 TVBox 并联网。退出应用、电视重启或 Android 杀掉进程后需要到电视上重新配对。网页只可查看状态及触发电视端已启用的自动找源（长按「远程管理」）。「已接收」只表示电视接受请求，不表示第三方片源刷新成功。可在电视断开或在网页解除绑定。

部署在独立 Worker，保留原自建模式，不使用主域名。只为 Worker 绑定 `tvbox.2020109.xyz`，同名记录如果正在服务其他用途，先停止，不覆盖记录。新建独立 D1，执行 `cloudflare-worker/managed/schema.sql`，绑定变量 `TVBOX_DB`，部署 `managed/worker.mjs`，关闭 workers.dev 和预览域名，设置 15 分钟清理计划。用 Wrangler 时在 `managed/wrangler.toml` 的部署副本补 `[[d1_databases]]` 配置：`binding = "TVBOX_DB"`、数据库名称和 ID。不要提交账号凭据。用户不需要 Cloudflare 账号。

配对码由电视本地安全随机生成，仅能使用一次，5 分钟过期。二维码使用 URL 片段，不作为 HTTP 请求的路径或查询参数发送；网页读取后清除片段。电视令牌和浏览器会话分别随机生成，服务端只保存哈希。浏览器会话通过 Secure、HttpOnly、SameSite Cookie 隔离，网页请求校验同源。设备只可收取自己的固定刷新指令，不存在任意 URL 访问、Shell 或局域网代理。配对和注册按 IP 限速，服务端定期清理过期记录。应依据使用人数和 Cloudflare 用量审核轮询频率和额度。

本地：`cd cloudflare-worker && npm ci --ignore-scripts && npm run test:managed`。上线前验证 HTTPS、未配对拒绝访问、双电视隔离、过期码不可重放、解除绑定以及命令收取。最终用蜂窝网络和装有对应 APK 的电视联调。
