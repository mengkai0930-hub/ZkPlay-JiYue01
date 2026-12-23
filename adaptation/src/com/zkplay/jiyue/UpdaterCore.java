package com.zkplay.jiyue;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Small pure helpers shared by the updater and its host-side tests. */
public final class UpdaterCore {
    public static final String OWNER = "mengkai0930-hub";
    public static final String REPO = "ZkPlay-JiYue01";
    public static final String API_ROOT = "https://api.github.com/repos/" + OWNER + "/" + REPO;
    public static final String WEB_ROOT = "https://github.com/" + OWNER + "/" + REPO;
    public static final String PACKAGE_NAME = "com.zkplay.zcar";
    public static final long MAX_APK_BYTES = 64L * 1024L * 1024L;
    private static final Pattern SHA256 = Pattern.compile("[0-9a-fA-F]{64}");
    private static final Pattern ASSET = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]{0,99}\\.apk");
    private static final Pattern SUM_LINE = Pattern.compile("^([0-9a-fA-F]{64})\\s+\\*?(.+)$");

    private UpdaterCore() {}

    public static boolean isSha256(String s) {
        return s != null && SHA256.matcher(s).matches();
    }

    public static String lowerSha256(String s) {
        if (!isSha256(s)) return null;
        return s.toLowerCase(Locale.ROOT);
    }

    public static boolean isSafeApkName(String s) {
        return s != null && ASSET.matcher(s).matches() && !s.contains("..");
    }

    public static String listedSha256(String sumsText, String exactName) {
        if (sumsText == null || exactName == null) return null;
        for (String raw : sumsText.split("\\r?\\n")) {
            Matcher m = SUM_LINE.matcher(raw.trim());
            if (m.matches() && exactName.equals(m.group(2).trim())) {
                return lowerSha256(m.group(1));
            }
        }
        return null;
    }

    public static boolean isUpdate(long remoteCode, long installedCode) {
        return remoteCode > installedCode;
    }

    public static boolean isAllowedAssetUrl(String url, String expectedName) {
        if (url == null || expectedName == null || !isSafeApkName(expectedName)) return false;
        String prefix = WEB_ROOT + "/releases/download/";
        return url.startsWith(prefix) && url.endsWith("/" + expectedName);
    }
}
