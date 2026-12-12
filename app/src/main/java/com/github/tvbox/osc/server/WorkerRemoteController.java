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

    private static final String MANAGED = "https://tvbox.2020109.xyz";
    private static final java.security.SecureRandom RANDOM = new java.security.SecureRandom();
    private static String randomHex(int size) {
        final byte[] data = new byte[size];
        RANDOM.nextBytes(data);
        StringBuilder hex = new StringBuilder(size * 2);
        for (byte v : data) hex.append(Character.forDigit((v & 255) >>> 4,16))
                .append(Character.forDigit(v & 15,16));
        return hex.toString();
    }

    public static void showManaged(Activity activity) {
        if (active != null) {
            if (active.managed) show(activity);
            else Toast.makeText(activity,"请先断开自建 Cloudflare 连接",Toast.LENGTH_LONG).show();
            return;
        }
        final Session session = new Session(activity.getApplicationContext(),
                HttpUrl.parse(MANAGED), randomHex(32), true);
        final String code = randomHex(16);
        final long deadline = android.os.SystemClock.elapsedRealtime() + 300000L;
        active=session;
        final android.widget.TextView details = new android.widget.TextView(activity);
        final android.widget.ImageView qr = new android.widget.ImageView(activity);
        final LinearLayout layout = new LinearLayout(activity);
        layout.setOrientation(LinearLayout.VERTICAL);
        final float dp=activity.getResources().getDisplayMetrics().density;
        layout.setPadding((int)(24*dp),(int)(10*dp),(int)(24*dp),(int)(8*dp));
        details.setTextSize(16);
        details.setGravity(android.view.Gravity.CENTER);
        qr.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        layout.addView(details);
        layout.addView(qr,new LinearLayout.LayoutParams(-1,(int)(176*dp)));
        final android.widget.TextView timer = new android.widget.TextView(activity);
        timer.setGravity(android.view.Gravity.CENTER);
        timer.setTextSize(14);
        layout.addView(timer);
        details.setText("正在联系远程管理服务…");
        AlertDialog dialog = new AlertDialog.Builder(activity).setTitle("统一网页配对")
                .setView(layout).setNegativeButton("取消",null).create();
        dialog.setOnDismissListener(d -> { if (active==session && !session.paired) stop(); });
        dialog.show();
        if (dialog.getWindow()!=null)
            dialog.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        session.pool.execute(() -> {
            try {
                JSONObject r=session.request("/v2/device/start",new JSONObject().put("code",code));
                if (r==null || r.optInt("expiresIn")!=300) throw new IOException("Pairing unavailable");
                if (active!=session) return;
                MAIN.post(() -> {
                    if (!dialog.isShowing() || active!=session) return;
                    details.setText("打开 "+MANAGED+"，或扫码。\n"+code.replaceAll("(.{4})(?!$)","$1-")
                            +"\n配对码 5 分钟内有效，请勿转发。");
                    qr.setImageBitmap(com.github.tvbox.osc.ui.tv.QRCodeGen.generateBitmap(MANAGED+"/#"+code,256,256,2));
                    qr.setContentDescription("一次性电视配对二维码");
                    MAIN.post(new Runnable() {
                        @Override public void run() {
                            if (!dialog.isShowing() || active!=session || session.paired) return;
                            final long left=Math.max(0,(deadline-android.os.SystemClock.elapsedRealtime()+999)/1000);
                            timer.setText(String.format(java.util.Locale.ROOT,
                                    "配对码剩余 %d:%02d　·　仅供本人使用",left/60,left%60));
                            if (left>0) MAIN.postDelayed(this,1000);
                        }
                    });
                });
                session.pool.scheduleWithFixedDelay(() -> {
                    if (!session.paired && android.os.SystemClock.elapsedRealtime()>=deadline) {
                        MAIN.post(() -> {
                            if (active==session) stop();
                            qr.setImageDrawable(null);
                            timer.setText("");
                            details.setText("配对码已过期，请关闭后重新打开。");
                        });
                        return;
                    }
                    session.poll();
                    if (session.paired) MAIN.post(() -> {
                        if (!dialog.isShowing()) return;
                        qr.setImageDrawable(null);
                        qr.setVisibility(android.view.View.GONE);
                        timer.setText("退出 TVBox 或电视重启后，需要重新配对。");
                        details.setText("已绑定\n可在浏览器查看状态和刷新片源。\n"+MANAGED);
                        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setText("返回");
                    });
                },0,10,TimeUnit.SECONDS);
            } catch (Exception e) {
                MAIN.post(() -> { if (active==session) stop();
                    if (dialog.isShowing()) details.setText("暂时无法连接管理网页，请稍后重试。");
                });
            }
        });
    }



    public static void show(Activity a) {
        Session session = active;
        if (session != null) {
            new AlertDialog.Builder(a).setTitle("Cloudflare 异地管理")
                    .setMessage(session.base.host() + "\n" + session.status
                            + "\n关闭 TVBox 进程后需要重新连接。")
                    .setPositiveButton("返回",null)
                    .setNegativeButton("断开连接",(d,w) ->
                            new AlertDialog.Builder(a).setTitle("断开远程管理？")
                                    .setMessage(session.managed?"断开后，此浏览器将不能继续管理这台电视。":"断开当前连接。")
                                    .setPositiveButton("断开",(confirm,button)->stop())
                                    .setNegativeButton("取消",null).show()).show();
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
            Session newSession=new Session(a.getApplicationContext(),url,token,false);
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
            if (old.managed) {
                HTTP.newCall(new Request.Builder().url(old.base.resolve("/v2/device/unpair"))
                        .header("Authorization","Bearer "+old.token)
                        .post(RequestBody.create(JSON,"{}")).build())
                        .enqueue(new okhttp3.Callback() {
                            @Override public void onFailure(Call call, IOException e) { }
                            @Override public void onResponse(Call call, Response response) { response.close(); }
                        });
            }
        }
    }

    private static final class Session {
        final Context context;
        final HttpUrl base;
        final String token;
        final boolean managed;
        volatile boolean paired;
        final ScheduledExecutorService pool=Executors.newSingleThreadScheduledExecutor();
        volatile Call current;
        volatile String status="正在连接";
        String lastId;

        Session(Context context,HttpUrl base,String token,boolean managed) {
            this.context=context; this.base=base; this.token=token; this.managed=managed;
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
                    if (managed && response.code()==401 && path.equals("/v2/device/poll"))
                        MAIN.post(() -> { if (active==this) stop(); });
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
                JSONObject response=request(managed?"/v2/device/poll":"/v1/device/poll",data);
                if (response==null || active!=this) return;
                if (managed) {
                    paired=response.optBoolean("paired");
                    status=paired?"已绑定":"等待网页配对";
                    if (!paired) return;
                } else status="已连接";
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
                request(managed?"/v2/device/ack":"/v1/device/ack",new JSONObject().put("id",id)
                        .put("result",accepted.get()?"accepted":"rejected"));
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            } catch (Exception e) { status="暂时无法连接，将自动重试"; }
        }
    }
}
