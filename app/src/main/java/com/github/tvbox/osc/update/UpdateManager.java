package com.github.tvbox.osc.update;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import com.github.tvbox.osc.ui.dialog.UpdateProgressDialog;
import com.github.tvbox.osc.util.HawkConfig;
import com.github.tvbox.osc.util.LOG;
import com.orhanobut.hawk.Hawk;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.util.Formatter;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * 应用内自动更新：检查、下载、校验、调起安装。
 *
 * 官方更新来自 etocs/tvbox 的 Release；镜像只传输 APK，安装前验证签名、散列与版本。
 */
public final class UpdateManager {

    /** 静默检查的最小间隔：24 小时。 */
    private static final long SILENT_CHECK_INTERVAL_MS = 24L * 60L * 60L * 1000L;

    private static final int MAX_UPDATE_METADATA = 256 * 1024;
    private static final long MAX_APK_BYTES = 180L * 1024L * 1024L;
    private static final java.util.concurrent.atomic.AtomicBoolean CHECKING =
            new java.util.concurrent.atomic.AtomicBoolean();
    private static final OkHttpClient UPDATE_HTTP = new OkHttpClient.Builder()
            .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
            .followRedirects(false).followSslRedirects(false).build();

    /** 下载用的临时文件名（先写 .tmp 再改名，避免半截包被装）。 */
    private static final String APK_TMP = "update.apk.tmp";
    private static final String APK_FILE = "update.apk";

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    /** 下载会话标记：新下载开始时递增，旧回调据此丢弃。 */
    private static final java.util.concurrent.atomic.AtomicInteger SESSION = new java.util.concurrent.atomic.AtomicInteger();

    private UpdateManager() {
    }

    /** 当前包的 versionCode；取不到按 0 处理（此时永远提示有新版本）。 */
    public static int currentVersionCode(Context context) {
        try {
            PackageInfo info = context.getPackageManager()
                    .getPackageInfo(context.getPackageName(), 0);
            return info.versionCode;
        } catch (PackageManager.NameNotFoundException e) {
            return 0;
        }
    }

    /** 静默检查：24 小时最多一次；没有更新或出错时完全不打扰。 */
    public static void checkSilently(Activity activity) {
        if (System.currentTimeMillis() - Hawk.get(HawkConfig.UPDATE_LAST_CHECK, 0L) < SILENT_CHECK_INTERVAL_MS) return;
        doCheck(activity, true);
    }

    /** 手动检查：结果无论如何都给提示。 */
    public static void checkManually(final Activity activity) {
        doCheck(activity, false);
    }

    private static void doCheck(final Activity activity, final boolean silent) {
        if (!CHECKING.compareAndSet(false,true)) {
            if (!silent) Toast.makeText(activity,"正在检查官方更新",Toast.LENGTH_SHORT).show();
            return;
        }
        Hawk.put(HawkConfig.UPDATE_LAST_CHECK, System.currentTimeMillis());
        if (!silent) Toast.makeText(activity,"正在检查官方更新",Toast.LENGTH_SHORT).show();
        EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                final UpdateInfo info;
                try { info=fetchUpdateInfo(); } finally { CHECKING.set(false); }
                MAIN.post(new Runnable() {
                    @Override
                    public void run() {
                        if (activity.isFinishing() || activity.isDestroyed()) {
                            return;
                        }
                        if (info == null) {
                            if (!silent) {
                                Toast.makeText(activity, "检查更新失败，请稍后再试", Toast.LENGTH_SHORT).show();
                            }
                            return;
                        }
                        if (!info.isNewerThan(currentVersionCode(activity))) {
                            if (!silent) {
                                Toast.makeText(activity, "已是最新版本", Toast.LENGTH_SHORT).show();
                            }
                            return;
                        }
                        showUpdateFound(activity, info);
                    }
                });
            }
        });
    }

    private static Response fetchHttps(String url, boolean mirrors) throws IOException {
        okhttp3.HttpUrl address=okhttp3.HttpUrl.parse(url);
        for (int hops=0; hops<5 && OfficialRelease.permits(address,mirrors); hops++) {
            Response res=UPDATE_HTTP.newCall(new Request.Builder().url(address).get().build()).execute();
            if (!res.isRedirect()) return res;
            String location=res.header("Location");
            res.close();
            address=location==null?null:address.resolve(location);
        }
        throw new IOException("Redirect outside approved update hosts");
    }

    private static UpdateInfo fetchUpdateInfo() {
        for (String url : new String[]{OfficialRelease.MANIFEST, OfficialRelease.OWN_MANIFEST}) {
            try (Response res=fetchHttps(url,false)) {
                if (!res.isSuccessful() || res.body()==null) continue;
                okio.BufferedSource source=res.body().source();
                if (source.request(MAX_UPDATE_METADATA+1L)) continue;
                UpdateInfo info=OfficialRelease.parse(source.readUtf8());
                if (info!=null) return info;
            } catch (IOException | RuntimeException ignored) {
                LOG.w("官方更新清单暂不可用");
            }
        }
        return null;
    }

    private static java.util.List<String> signers(PackageInfo info) throws Exception {
        android.content.pm.Signature[] current=Build.VERSION.SDK_INT>=28
                ? (info.signingInfo==null?null:info.signingInfo.getApkContentsSigners()) : info.signatures;
        java.util.List<String> hashes=new java.util.ArrayList<>();
        if (current!=null) for (android.content.pm.Signature signature : current) {
            byte[] bytes=MessageDigest.getInstance("SHA-256").digest(signature.toByteArray());
            StringBuilder hex=new StringBuilder(64);
            for(byte b:bytes) hex.append(Character.forDigit((b & 255) >>> 4,16))
                    .append(Character.forDigit(b & 15,16));
            hashes.add(hex.toString());
        }
        return hashes;
    }

    private static int signingFlags() {
        return Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES;
    }

    private static boolean verifiedPackage(Context ctx, File file, UpdateInfo info) {
        try {
            PackageManager pm=ctx.getPackageManager();
            PackageInfo installed=pm.getPackageInfo(ctx.getPackageName(),signingFlags());
            PackageInfo archive=pm.getPackageArchiveInfo(file.getAbsolutePath(),signingFlags());
            return archive!=null && ctx.getPackageName().equals(archive.packageName)
                    && archive.versionCode==info.versionCode && archive.versionCode>installed.versionCode
                    && info.versionName.equals(archive.versionName)
                    && OfficialRelease.sameOfficialSigner(signers(installed),signers(archive));
        } catch (Exception e) { return false; }
    }

    /** 发现新版本的确认弹窗。 */
    private static void showUpdateFound(final Activity activity, final UpdateInfo info) {
        String tip = "发现新版本 " + info
                + "（当前 v" + currentVersionCode(activity) + "）";
        if (!TextUtils.isEmpty(info.changelog)) {
            tip += "\n\n" + info.changelog;
        }
        tip += "\n\n优先尝试 GitHub 加速线路。校验通过后，按系统提示确认覆盖安装。";
        new com.github.tvbox.osc.ui.dialog.TipDialog(activity, tip, "立即更新", "暂不",
                new com.github.tvbox.osc.ui.dialog.TipDialog.OnListener() {
                    @Override
                    public void left() {
                        try {
                            if (!signers(activity.getPackageManager().getPackageInfo(activity.getPackageName(),signingFlags()))
                                    .equals(java.util.Collections.singletonList(OfficialRelease.SIGNER))) {
                                Toast.makeText(activity,"当前版本签名不同，不能覆盖安装",Toast.LENGTH_LONG).show();
                                return;
                            }
                            startDownload(activity, info);
                        } catch (Exception e) {
                            Toast.makeText(activity,"无法校验当前安装签名",Toast.LENGTH_LONG).show();
                        }
                    }

                    @Override
                    public void right() {
                    }

                    @Override
                    public void cancel() {
                    }
                }).show();
    }

    /** 弹出进度框并开始下载，下载完校验后调起系统安装。 */
    private static void startDownload(final Activity activity, final UpdateInfo info) {
        final UpdateProgressDialog dialog = new UpdateProgressDialog(activity,
                new UpdateProgressDialog.OnCancelListener() {
                    @Override
                    public void onCancel() {
                        SESSION.incrementAndGet();
                    }
                });
        dialog.show();
        final int session = SESSION.incrementAndGet();
        EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                final File apk = downloadApk(activity, info, session, dialog);
                MAIN.post(new Runnable() {
                    @Override
                    public void run() {
                        if (SESSION.get() != session) {
                            return; // 用户已取消
                        }
                        if (activity.isFinishing() || activity.isDestroyed()) {
                            return;
                        }
                        if (apk == null) {
                            dialog.dismiss();
                            Toast.makeText(activity, "下载或校验失败，未启动安装", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        dialog.dismiss();
                        installApk(activity, apk);
                    }
                });
            }
        });
    }

    /** 按顺序尝试所有下载地址；全部失败返回 null。进度回调已切到主线程。 */
    private static File downloadApk(Context context, UpdateInfo info, int session,
                                    final UpdateProgressDialog dialog) {
        File out = new File(context.getCacheDir(), APK_FILE);
        for (String url : info.apk) {
            if (SESSION.get() != session) {
                return null;
            }
            publishProgress(dialog, 0, 0, 0);
            File file = downloadOne(context, url, out, session, dialog);
            if (file != null && SESSION.get()==session
                    && verifySha256(file,info.sha256) && verifiedPackage(context,file,info)) return file;
            if (file != null) {
                LOG.w("更新包校验失败，尝试下一条线路");
                file.delete();
            }
        }
        return null;
    }

    private static File downloadOne(Context context, String url, File out,
                                    int session, final UpdateProgressDialog dialog) {
        File tmp = new File(context.getCacheDir(), APK_TMP);
        InputStream in = null;
        FileOutputStream fos = null;
        Response response = null;
        try {
            response = fetchHttps(url,true);
            if (!response.isSuccessful() || response.body() == null) {
                return null;
            }
            long total = response.body().contentLength();
            if (total==0 || total>MAX_APK_BYTES) return null;
            in = response.body().byteStream();
            fos = new FileOutputStream(tmp);
            byte[] buf = new byte[16384];
            long done = 0;
            long lastPost = 0;
            int n;
            while ((n = in.read(buf)) != -1) {
                if (SESSION.get() != session) {
                    return null;
                }
                done += n;
                if (done>MAX_APK_BYTES) return null;
                fos.write(buf, 0, n);
                // 进度按 100ms 节流，避免刷爆主线程
                if (System.currentTimeMillis() - lastPost > 100) {
                    lastPost = System.currentTimeMillis();
                    publishProgress(dialog, done, total, 100);
                }
            }
            if (done==0 || (total>0 && done!=total)) return null;
            fos.flush();
            fos.close();
            fos = null;
            publishProgress(dialog, done, done, 100);
            if (out.exists() && !out.delete()) {
                return null;
            }
            return tmp.renameTo(out) ? out : null;
        } catch (IOException | RuntimeException t) {
            LOG.w("更新包线路不可用");
            return null;
        } finally {
            closeQuietly(in);
            closeQuietly(fos);
            if (response != null) response.close();
            if (tmp.exists()) tmp.delete();
        }
    }

    private static void publishProgress(final UpdateProgressDialog dialog,
                                        final long done, final long total, final long percentRaw) {
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                int percent = total > 0 ? (int) (done * 100 / total)
                        : (int) Math.min(99, percentRaw);
                dialog.updateProgress(percent, done, total);
            }
        });
    }

    /** 校验文件 SHA-256；SHA-256 缺失或格式不正确时拒绝安装。 */
    static boolean verifySha256(File file, String expected) {
        if (expected == null || !expected.trim().matches("[0-9a-fA-F]{64}")) {
            return false;
        }
        FileInputStream in = null;
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            in = new FileInputStream(file);
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) != -1) {
                digest.update(buf, 0, n);
            }
            StringBuilder sb = new StringBuilder();
            Formatter formatter = new Formatter(sb);
            for (byte b : digest.digest()) {
                formatter.format("%02x", b);
            }
            formatter.close();
            return sb.toString().equalsIgnoreCase(expected.trim());
        } catch (Throwable t) {
            LOG.w("更新包校验异常：" + t.getMessage());
            return false;
        } finally {
            closeQuietly(in);
        }
    }

    /** 调起系统安装器。API 24+ 走 FileProvider（file:// 在 Nougat 上直接崩）。 */
    private static void installApk(Activity activity, File apk) {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                Uri uri = FileProvider.getUriForFile(activity,
                        activity.getPackageName() + ".fileprovider", apk);
                intent.setDataAndType(uri, "application/vnd.android.package-archive");
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } else {
                intent.setDataAndType(Uri.fromFile(apk), "application/vnd.android.package-archive");
            }
            activity.startActivity(intent);
        } catch (Throwable t) {
            LOG.e("调起安装失败", t);
            Toast.makeText(activity, "无法调起安装：" + t.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private static void closeQuietly(java.io.Closeable c) {
        if (c != null) {
            try {
                c.close();
            } catch (Throwable ignored) {
            }
        }
    }
}
