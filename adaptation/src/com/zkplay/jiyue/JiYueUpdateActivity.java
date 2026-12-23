package com.zkplay.jiyue;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * ZkPlay JiYue 01 manual update centre. No login/token input. No network
 * activity occurs until the user explicitly taps Check, Download or Install.
 */
public final class JiYueUpdateActivity extends Activity {
    private static final int COLOR_BG = Color.rgb(11, 18, 29);
    private static final int COLOR_TEXT = Color.rgb(238, 244, 252);
    private static final int COLOR_MUTED = Color.rgb(164, 181, 202);
    private static final int COLOR_ACCENT = Color.rgb(125, 211, 252);
    private static final int COLOR_OK = Color.rgb(134, 239, 172);
    private static final int COLOR_WARN = Color.rgb(253, 186, 116);
    private static final int COLOR_ERR = Color.rgb(252, 165, 165);
    private static final int MAX_JSON_BYTES = 512 * 1024;
    private static final int MAX_SUMS_BYTES = 128 * 1024;

    private final ExecutorService io = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "zkplay-jiyue-update");
        t.setDaemon(true);
        return t;
    });
    private TextView statusView;
    private TextView detailView;
    private Button checkButton;
    private Button downloadButton;
    private Button installButton;
    private volatile UpdateInfo pending;
    private volatile File verifiedApk;
    private volatile boolean busy;
    private String installedName = "?";
    private long installedCode;

    private static final class UpdateInfo {
        final String versionName;
        final long versionCode;
        final String apkName;
        final String apkSha256;
        final String apkUrl;
        final String sumsUrl;
        final String tag;

        UpdateInfo(String versionName, long versionCode, String apkName, String apkSha256,
                   String apkUrl, String sumsUrl, String tag) {
            this.versionName = versionName;
            this.versionCode = versionCode;
            this.apkName = apkName;
            this.apkSha256 = apkSha256;
            this.apkUrl = apkUrl;
            this.sumsUrl = sumsUrl;
            this.tag = tag;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        JiYueRuntime.applyActivityWindow(this);
        buildUi();
        refreshInstalled();
        setStatus("待命。不会自动检查、下载或安装。", COLOR_ACCENT);
    }

    @Override
    protected void onResume() {
        super.onResume();
        JiYueRuntime.applyActivityWindow(this);
    }

    @Override
    protected void onDestroy() {
        io.shutdownNow();
        super.onDestroy();
    }

    private int dp(int value) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics());
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(COLOR_BG);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(22);
        root.setPadding(pad, pad, pad, pad);
        scroll.addView(root, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView title = text("ZkPlay 极越01 · 更新中心", 27, COLOR_TEXT);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        root.addView(title);
        root.addView(text("独立包：com.zkplay.zcar　｜　仅手动操作　｜　公开 GitHub 源", 14, COLOR_MUTED));
        addSpacer(root, 14);
        root.addView(text("当前安装", 15, COLOR_ACCENT));
        detailView = text("", 16, COLOR_TEXT);
        detailView.setTextIsSelectable(true);
        root.addView(detailView);
        addSpacer(root, 16);

        statusView = text("", 17, COLOR_ACCENT);
        statusView.setTextIsSelectable(true);
        statusView.setPadding(dp(14), dp(13), dp(14), dp(13));
        statusView.setBackgroundColor(Color.rgb(21, 38, 57));
        root.addView(statusView);
        addSpacer(root, 16);

        checkButton = button("检查更新");
        checkButton.setOnClickListener(v -> startCheck());
        root.addView(checkButton);
        addSpacer(root, 10);

        downloadButton = button("下载更新");
        downloadButton.setEnabled(false);
        downloadButton.setOnClickListener(v -> startDownload());
        root.addView(downloadButton);
        addSpacer(root, 10);

        installButton = button("安装更新");
        installButton.setEnabled(false);
        installButton.setOnClickListener(v -> installVerified());
        root.addView(installButton);
        addSpacer(root, 18);

        TextView flow = text("手动流程：检查更新 → 下载更新 → SHA-256 校验 → 安装 → 在 Android 系统安装界面确认覆盖安装。\r\n\r\n"
                + "校验规则：同包名、同签名证书、versionCode 必须高于已安装版本。校验失败不会向安装器交包。\r\n\r\n"
                + "更新源：https://github.com/" + UpdaterCore.OWNER + "/" + UpdaterCore.REPO + "/releases\r\n\r\n"
                + "原 ZkPlay 的上游在线更新入口已停用；本页不保存 GitHub Token，也不需要 GitHub 登录。", 14, COLOR_MUTED);
        flow.setTextIsSelectable(true);
        root.addView(flow);
        addSpacer(root, 16);

        Button openButton = button("返回 ZkPlay");
        openButton.setOnClickListener(v -> {
            Intent launch = getPackageManager().getLaunchIntentForPackage(getPackageName());
            if (launch != null) startActivity(launch);
        });
        root.addView(openButton);
        setContentView(scroll);
    }

    private TextView text(String value, int sp, int color) {
        TextView v = new TextView(this);
        v.setText(value);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        v.setTextColor(color);
        v.setLineSpacing(0f, 1.12f);
        return v;
    }

    private Button button(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        b.setAllCaps(false);
        b.setSingleLine(true);
        b.setMinimumHeight(dp(54));
        b.setEnabled(true);
        return b;
    }

    private static void addSpacer(LinearLayout parent, int dp) {
        View v = new View(parent.getContext());
        parent.addView(v, new LinearLayout.LayoutParams(1, dp));
    }

    private void refreshInstalled() {
        try {
            PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            installedName = pi.versionName == null ? "?" : pi.versionName;
            installedCode = versionCode(pi);
            detailView.setText("版本: " + installedName + "　versionCode: " + installedCode + "\r\n"
                    + "更新来源: " + UpdaterCore.OWNER + "/" + UpdaterCore.REPO + "（公开 Release）\r\n"
                    + JiYueRuntime.diagnosticSummary(this));
        } catch (PackageManager.NameNotFoundException e) {
            detailView.setText("无法读取安装包信息");
        }
    }

    private void setStatus(String message, int color) {
        statusView.setText(message);
        statusView.setTextColor(color);
    }

    private void uiStatus(String message, int color) {
        runOnUiThread(() -> {
            if (!isFinishing() && !isDestroyed()) setStatus(message, color);
        });
    }

    private void setBusy(boolean value) {
        busy = value;
        checkButton.setEnabled(!value);
        installButton.setEnabled(!value && verifiedApk != null && verifiedApk.isFile());
        downloadButton.setEnabled(!value && pending != null && verifiedApk == null);
    }

    private void startCheck() {
        if (busy) return;
        busy = true;
        setBusy(true);
        verifiedApk = null;
        pending = null;
        setStatus("正在检查公开 GitHub Release…", COLOR_ACCENT);
        io.execute(() -> {
            try {
                final UpdateInfo info = fetchLatest();
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (info == null) {
                        setBusy(false);
                        setStatus("已是最新版本（已安装 " + installedName + " / " + installedCode + "）。", COLOR_OK);
                    } else {
                        pending = info;
                        setBusy(false);
                        setStatus("发现新版本 " + info.versionName + "（versionCode " + info.versionCode + "）。点击“下载更新”后才开始下载。", COLOR_WARN);
                        downloadButton.setText("下载更新 · " + info.versionName);
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    setBusy(false);
                    setStatus("检查更新失败：" + messageOf(e), COLOR_ERR);
                });
            }
        });
    }

    private void startDownload() {
        final UpdateInfo info = pending;
        if (busy || info == null) return;
        busy = true;
        setBusy(true);
        setStatus("开始下载 " + info.apkName + "…", COLOR_ACCENT);
        io.execute(() -> {
            File tmp = null;
            File out = null;
            try {
                File dir = new File(getCacheDir(), "update");
                if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("无法创建更新缓存目录");
                tmp = new File(dir, info.apkName + ".part");
                out = new File(dir, info.apkName);
                if (tmp.exists()) tmp.delete();
                if (out.exists()) out.delete();
                downloadTo(info.apkUrl, tmp, info.apkName);
                if (!tmp.renameTo(out)) throw new IOException("无法落盘下载的 APK");
                tmp = null;
                uiStatus("下载完成，正在读取 SHA256SUMS.txt 并计算 SHA-256…", COLOR_ACCENT);
                String sums = httpText(info.sumsUrl, "text/plain", MAX_SUMS_BYTES);
                String listed = UpdaterCore.listedSha256(sums, info.apkName);
                if (listed == null) throw new IOException("SHA256SUMS.txt 没有该 APK 的条目");
                if (!listed.equals(info.apkSha256)) throw new IOException("update-manifest 与 SHA256SUMS.txt 不一致");
                String actual = sha256(out);
                if (!actual.equals(info.apkSha256)) throw new IOException("APK SHA-256 不匹配，可能下载损坏或被替换");
                uiStatus("SHA-256 一致。正在核对包名、versionCode 与签名证书…", COLOR_ACCENT);
                validateArchive(out, info);
                verifiedApk = out;
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    setBusy(false);
                    installButton.setText("安装 " + info.versionName);
                    setStatus("校验通过：SHA-256、包名、签名证书、versionCode 均符合。点击“安装 " + info.versionName + "”交给 Android 系统安装器。", COLOR_OK);
                });
            } catch (Exception e) {
                if (tmp != null) tmp.delete();
                if (out != null) out.delete();
                verifiedApk = null;
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    setBusy(false);
                    setStatus("下载或校验失败：" + messageOf(e) + "。没有交给安装器，请重试。", COLOR_ERR);
                });
            }
        });
    }

    private void installVerified() {
        final File apk = verifiedApk;
        if (busy || apk == null || !apk.isFile()) {
            setStatus("没有已通过校验的 APK。请先重新下载并校验。", COLOR_ERR);
            return;
        }
        try {
            Uri uri = new Uri.Builder().scheme("content").authority(JiYueRuntime.UPDATE_AUTHORITY)
                    .appendPath(apk.getName()).build();
            Intent install = new Intent(Intent.ACTION_VIEW);
            install.setDataAndType(uri, "application/vnd.android.package-archive");
            install.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(install);
            setStatus("已交给 Android 系统安装器。请在系统界面确认；签名或版本不符时 Android 会拒绝覆盖。", COLOR_OK);
        } catch (RuntimeException e) {
            setStatus("无法调起系统安装器：" + messageOf(e), COLOR_ERR);
        }
    }

    private UpdateInfo fetchLatest() throws Exception {
        String latestJson = httpText(UpdaterCore.API_ROOT + "/releases/latest", "application/vnd.github+json", MAX_JSON_BYTES);
        JSONObject release = new JSONObject(latestJson);
        if (release.optBoolean("draft", true)) throw new IOException("最新 Release 仍是草稿");
        if (release.optBoolean("prerelease", false)) throw new IOException("最新 Release 是预发布版本，不自动采用");
        JSONArray assets = release.getJSONArray("assets");
        String manifestUrl = null;
        String sumsUrl = null;
        String apkUrl = null;
        for (int i = 0; i < assets.length(); i++) {
            JSONObject a = assets.optJSONObject(i);
            if (a == null) continue;
            String name = a.optString("name");
            String url = a.optString("browser_download_url");
            if ("update-manifest.json".equals(name)) manifestUrl = url;
            if ("SHA256SUMS.txt".equals(name)) sumsUrl = url;
        }
        if (manifestUrl == null || sumsUrl == null) throw new IOException("Release 缺少 update-manifest.json 或 SHA256SUMS.txt");
        requireReleaseUrl(manifestUrl, "update-manifest.json");
        requireReleaseUrl(sumsUrl, "SHA256SUMS.txt");
        JSONObject m = new JSONObject(httpText(manifestUrl, "application/json", MAX_JSON_BYTES));
        if (m.optInt("schemaVersion", 0) != 1) throw new IOException("不支持的更新清单版本");
        if (!UpdaterCore.PACKAGE_NAME.equals(m.optString("packageName")) || !getPackageName().equals(m.optString("packageName"))) {
            throw new IOException("更新清单包名不是本应用");
        }
        String name = m.optString("apkName");
        if (!UpdaterCore.isSafeApkName(name)) throw new IOException("更新清单 APK 文件名不合法");
        String manifestHash = UpdaterCore.lowerSha256(m.optString("apkSha256"));
        if (manifestHash == null) throw new IOException("更新清单缺少合法 SHA-256");
        long remoteCode = m.optLong("versionCode", 0);
        String remoteName = m.optString("versionName", "");
        if (remoteCode <= 0 || remoteName.length() == 0) throw new IOException("更新清单缺少版本信息");
        for (int i = 0; i < assets.length(); i++) {
            JSONObject a = assets.optJSONObject(i);
            if (a != null && name.equals(a.optString("name"))) apkUrl = a.optString("browser_download_url");
        }
        if (apkUrl == null || !UpdaterCore.isAllowedAssetUrl(apkUrl, name)) throw new IOException("Release 中没有清单声明的 APK");
        if (!UpdaterCore.isUpdate(remoteCode, installedCode)) return null;
        return new UpdateInfo(remoteName, remoteCode, name, manifestHash, apkUrl, sumsUrl, release.optString("tag_name", ""));
    }

    private static void requireReleaseUrl(String url, String name) throws IOException {
        String prefix = UpdaterCore.WEB_ROOT + "/releases/download/";
        if (url == null || !url.startsWith(prefix) || !url.endsWith("/" + name)) throw new IOException("更新资产地址不在 ZkPlay-JiYue01 的 Release 中");
    }

    private static String httpText(String url, String accept, int maxBytes) throws IOException {
        HttpURLConnection c = open(url, accept);
        InputStream in = null;
        try {
            int code = c.getResponseCode();
            if (code < 200 || code >= 300) throw new IOException("GitHub HTTP " + code);
            in = c.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int total = 0;
            while (true) {
                int n = in.read(buf);
                if (n < 0) break;
                total += n;
                if (total > maxBytes) throw new IOException("响应超过大小上限");
                out.write(buf, 0, n);
            }
            return out.toString("UTF-8");
        } finally {
            if (in != null) try { in.close(); } catch (IOException ignored) {}
            c.disconnect();
        }
    }

    private static HttpURLConnection open(String url, String accept) throws IOException {
        URL u = new URL(url);
        if (!"https".equalsIgnoreCase(u.getProtocol())) throw new IOException("只允许 HTTPS");
        HttpURLConnection c = (HttpURLConnection) u.openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setUseCaches(false);
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("Accept", accept);
        c.setRequestProperty("User-Agent", "ZkPlay-JiYue01-Manual-Updater");
        return c;
    }

    private void downloadTo(String url, File destination, String displayName) throws IOException {
        HttpURLConnection c = open(url, "application/octet-stream");
        InputStream in = null;
        FileOutputStream out = null;
        try {
            int code = c.getResponseCode();
            if (code < 200 || code >= 300) throw new IOException("下载 HTTP " + code);
            long expected = c.getContentLengthLong();
            if (expected > UpdaterCore.MAX_APK_BYTES) throw new IOException("APK 超过 64 MiB 上限");
            in = c.getInputStream();
            out = new FileOutputStream(destination);
            byte[] buf = new byte[65536];
            long total = 0;
            int lastPercent = -1;
            while (true) {
                int n = in.read(buf);
                if (n < 0) break;
                out.write(buf, 0, n);
                total += n;
                if (total > UpdaterCore.MAX_APK_BYTES) throw new IOException("APK 超过 64 MiB 上限");
                if (expected > 0) {
                    int p = (int) Math.min(100L, total * 100L / expected);
                    if (p != lastPercent) {
                        lastPercent = p;
                        uiStatus("正在下载 " + displayName + " · " + p + "%", COLOR_ACCENT);
                    }
                }
            }
            out.flush();
            if (expected > 0 && total != expected) throw new IOException("下载不完整");
            if (total <= 0) throw new IOException("下载为空");
        } finally {
            if (out != null) try { out.close(); } catch (IOException ignored) {}
            if (in != null) try { in.close(); } catch (IOException ignored) {}
            c.disconnect();
        }
    }

    private static String sha256(File file) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        InputStream in = new java.io.FileInputStream(file);
        try {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) >= 0) md.update(buf, 0, n);
        } finally {
            in.close();
        }
        return hex(md.digest());
    }

    private static String hex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) sb.append(String.format(java.util.Locale.ROOT, "%02x", b & 0xff));
        return sb.toString();
    }

    @SuppressWarnings("deprecation")
    private void validateArchive(File file, UpdateInfo info) throws Exception {
        PackageManager pm = getPackageManager();
        int flags = Build.VERSION.SDK_INT >= 28 ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
        PackageInfo installed = pm.getPackageInfo(getPackageName(), flags);
        PackageInfo archive = pm.getPackageArchiveInfo(file.getAbsolutePath(), flags);
        if (archive == null) throw new IOException("文件不是 Android 能解析的 APK");
        if (!getPackageName().equals(archive.packageName)) throw new IOException("APK 包名不匹配");
        long archiveCode = versionCode(archive);
        if (archiveCode != info.versionCode) throw new IOException("APK 实际 versionCode 与更新清单不一致");
        if (archiveCode <= versionCode(installed)) throw new IOException("APK versionCode 没有递增");
        byte[][] installedCerts = certDigests(installed);
        byte[][] archiveCerts = certDigests(archive);
        boolean same = false;
        for (byte[] a : archiveCerts) for (byte[] b : installedCerts) if (Arrays.equals(a, b)) same = true;
        if (!same) throw new IOException("APK 签名证书与已安装版本不一致");
    }

    private static long versionCode(PackageInfo pi) {
        return Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode;
    }

    @SuppressWarnings("deprecation")
    private static byte[][] certDigests(PackageInfo pi) throws Exception {
        Signature[] signatures;
        if (Build.VERSION.SDK_INT >= 28 && pi.signingInfo != null) {
            signatures = pi.signingInfo.getApkContentsSigners();
        } else {
            signatures = pi.signatures;
        }
        if (signatures == null || signatures.length == 0) throw new IOException("无法读取 APK 签名");
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[][] result = new byte[signatures.length][];
        for (int i = 0; i < signatures.length; i++) result[i] = md.digest(signatures[i].toByteArray());
        return result;
    }

    private static String messageOf(Throwable e) {
        String s = e.getMessage();
        return s == null || s.length() == 0 ? e.getClass().getSimpleName() : s;
    }
}
