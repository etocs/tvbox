package com.github.tvbox.osc.server;

import android.app.Activity;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;
import androidx.appcompat.app.AlertDialog;
import com.github.tvbox.osc.BuildConfig;
import com.github.tvbox.osc.finder.AutoSourceManager;
import java.io.IOException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import okhttp3.Call;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.json.JSONObject;

/** App-initiated HTTPS only: no inbound socket or Cloudflare account credentials. */
public final class WorkerRemoteController {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");
    private static final OkHttpClient HTTP = new OkHttpClient.Builder().followRedirects(false)
            .followSslRedirects(false).connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS).build();
    private static volatile Session active;

    private WorkerRemoteController() {}

    public static void show(Activity a) {
        Session session = active;
        if (session != null) {
            new AlertDialog.Builder(a).setTitle("Cloudflare 异地管理")
                    .setMessage(session.base.host() + "\n" + session.status
                            + "\n关闭 TVBox 进程后需要重新连接。")
                    .setPositiveButton("返回",null)
                    .setNegativeButton("断开连接",(d,w)->stop()).show();
            return;
        }
        LinearLayout fields = new LinearLayout(a);
        fields.setOrientation(LinearLayout.VERTICAL);
        fields.setPadding(24, 0, 24, 0);
        EditText host = new EditText(a);
        host.setSingleLine(true);
        host.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        host.setHint("https://tvbox-device.example.com");
        fields.addView(host);
        EditText key = new EditText(a);
        key.setSingleLine(true);
        key.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        key.setHint("本机配对令牌：64 位小写十六进制");
        fields.addView(key);
        AlertDialog dialog = new AlertDialog.Builder(a).setTitle("连接 Cloudflare 管理")
                .setMessage("只输入你自己部署的设备域名及设备令牌。令牌只保留在本次运行内。")
                .setView(fields).setNegativeButton("取消",null)
                .setPositiveButton("连接",null).create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            HttpUrl url=HttpUrl.parse(host.getText().toString().trim());
            String token=key.getText().toString().trim();
            if (url==null || !url.isHttps() || !url.username().isEmpty() || !url.password().isEmpty()
                    || !"/".equals(url.encodedPath()) || url.query()!=null || url.fragment()!=null
                    || url.port()!=443 || !token.matches("[a-f0-9]{64}")) {
                Toast.makeText(a,"请输入 HTTPS 设备域名和正确格式的设备令牌",Toast.LENGTH_LONG).show();
                return;
            }
            Session newSession=new Session(a.getApplicationContext(),url,token);
            stop();
            active=newSession;
            newSession.pool.scheduleWithFixedDelay(newSession::poll,0,10,TimeUnit.SECONDS);
            key.setText("");
            dialog.dismiss();
        }));
        dialog.show();
    }

    public static void stop() {
        Session old=active;
        active=null;
        if (old!=null) {
            Call service=old.current;
            if (service!=null) service.cancel();
            old.pool.shutdownNow();
        }
    }

    private static final class Session {
        final Context context;
        final HttpUrl base;
        final String token;
        final ScheduledExecutorService pool=Executors.newSingleThreadScheduledExecutor();
        volatile Call current;
        volatile String status="正在连接";
        String lastId;

        Session(Context context,HttpUrl base,String token) {
            this.context=context; this.base=base; this.token=token;
        }

        JSONObject request(String path,JSONObject data) throws Exception {
            if (active!=this) throw new IOException("stopped");
            Call call=HTTP.newCall(new Request.Builder().url(base.resolve(path))
                    .header("Authorization","Bearer "+token)
                    .post(RequestBody.create(JSON,data.toString())).build());
            current=call;
            if (active!=this) { call.cancel(); throw new IOException("stopped"); }
            try (Response response=call.execute()) {
                if (!response.isSuccessful() || response.body()==null) {
                    status=response.code()==401 ? "设备令牌未通过验证" : "连接失败（HTTP "+response.code()+"）";
                    return null;
                }
                okio.BufferedSource source=response.body().source();
                if (source.request(2049)) throw new IOException("unexpected response");
                return new JSONObject(source.readUtf8());
            } finally { current=null; }
        }

        void poll() {
            if (active!=this) return;
            try {
                AutoSourceManager manager=AutoSourceManager.get(context);
                AutoSourceManager.State state=manager.state();
                JSONObject data=new JSONObject().put("version",BuildConfig.VERSION_NAME)
                        .put("enabled",AutoSourceManager.isDiscoveryEnabled(context))
                        .put("refreshing",state.isRefreshing()).put("sources",state.getUsableCount());
                JSONObject response=request("/v1/device/poll",data);
                if (response==null || active!=this) return;
                status="已连接";
                JSONObject command=response.optJSONObject("command");
                if (command==null) return;
                String id=command.optString("id","");
                if (!id.matches("[a-f0-9-]{36}") || id.equals(lastId)) return;
                lastId=id;
                AtomicBoolean accepted=new AtomicBoolean(false);
                CountDownLatch queued=new CountDownLatch(1);
                final long deadline=android.os.SystemClock.elapsedRealtime()+1500L;
                MAIN.post(() -> {
                    try {
                        if (active==this && android.os.SystemClock.elapsedRealtime() < deadline
                                && "refresh_sources".equals(command.optString("action"))
                                && AutoSourceManager.isDiscoveryEnabled(context)) {
                            manager.refreshAsync(true);
                            accepted.set(true);
                        }
                    } finally { queued.countDown(); }
                });
                queued.await(2,TimeUnit.SECONDS);
                request("/v1/device/ack",new JSONObject().put("id",id)
                        .put("result",accepted.get()?"accepted":"rejected"));
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            } catch (Exception e) { status="暂时无法连接，将自动重试"; }
        }
    }
}
