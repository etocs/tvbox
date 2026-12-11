package com.github.tvbox.osc.server;

import android.app.Activity;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import androidx.appcompat.app.AlertDialog;
import com.github.tvbox.osc.BuildConfig;
import com.github.tvbox.osc.finder.AutoSourceManager;
import java.io.IOException;

/** Device-local opt-in and one-hour key rotation. No secret is stored or logged. */
public final class RemoteAdminController {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static RemoteAdminServer active;
    private static final long SESSION_MS = 60L * 60L * 1000L;

    private RemoteAdminController() {}

    public static void show(Activity activity) {
        if (active != null && active.expired()) stop();
        if (active != null) {
            showPairing(activity);
            return;
        }
        new AlertDialog.Builder(activity).setTitle("远程管理")
                .setMessage("开启一小时配对会话。仅允许查看状态和刷新已启用的找源。请通过受 Cloudflare Access 保护的域名访问，不要公开配对码。")
                .setNegativeButton("取消", null)
                .setPositiveButton("开启", (dialog, which) -> start(activity)).show();
    }

    private static void start(Activity activity) {
        if (active != null) { showPairing(activity); return; }
        final Context context = activity.getApplicationContext();
        final AutoSourceManager manager = AutoSourceManager.get(context);
        final RemoteAdminServer server = new RemoteAdminServer(new RemoteAdminServer.Actions() {
            @Override public String statusJson() {
                AutoSourceManager.State state = manager.state();
                return "{\"version\":\"" + BuildConfig.VERSION_NAME + "\",\"discoveryEnabled\":"
                        + AutoSourceManager.isDiscoveryEnabled(context) + ",\"refreshing\":"
                        + state.isRefreshing() + ",\"sourceCount\":" + state.getUsableCount() + "}";
            }
            @Override public boolean refreshSources() {
                if (!AutoSourceManager.isDiscoveryEnabled(context)) return false;
                MAIN.post(() -> { if (AutoSourceManager.isDiscoveryEnabled(context)) manager.refreshAsync(true); });
                return true;
            }
        });
        try {
            server.start(5000, true);
            active = server;
            MAIN.postDelayed(() -> { if (active == server) stop(); }, SESSION_MS);
            showPairing(activity);
        } catch (IOException failure) {
            server.stop();
            new AlertDialog.Builder(activity).setTitle("无法启动远程管理")
                    .setMessage("本机 9988 端口不可用。").setPositiveButton("关闭", null).show();
        }
    }

    public static void stop() {
        if (active != null) {
            active.stop();
            active = null;
        }
    }

    private static void showPairing(Activity activity) {
        new AlertDialog.Builder(activity).setTitle("远程管理已开启")
                .setMessage("端口：9988（仅本机）\n配对码：" + active.localPairingKey()
                        + "\n一小时后失效。请在已部署 Cloudflare Access 的管理网页输入配对码。")
                .setNegativeButton("关闭会话", (dialog, which) -> stop())
                .setPositiveButton("完成", null).show();
    }
}
