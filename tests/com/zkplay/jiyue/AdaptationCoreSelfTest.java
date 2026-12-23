package com.zkplay.jiyue;

public final class AdaptationCoreSelfTest {
    private static int passed;
    private static void check(boolean ok, String name) {
        if (!ok) throw new AssertionError("FAIL " + name);
        passed++;
        System.out.println("PASS " + name);
    }
    public static void main(String[] args) {
        JiYueGeometry.Bounds full = JiYueGeometry.forDisplay(6480, 960);
        check(full.toString().equals("(2160,0,6480,960) 4320x960"), "6480x960 targets exactly screens 2+3");
        check(JiYueGeometry.isFullSixK(full), "full 6K recognized");
        check(full.left >= JiYueGeometry.PANEL_PX, "driver screen pixels untouched (x>=2160)");
        check(full.right == JiYueGeometry.FULL_RIGHT && full.height() == 960, "right edge and full height preserved");
        JiYueGeometry.Bounds wide = JiYueGeometry.forDisplay(7680, 960);
        check(wide.left == 2160 && wide.right == 6480, "wider canvas still capped at x=6480");
        for (int width : new int[]{2160, 2032, 2183}) {
            JiYueGeometry.Bounds one = JiYueGeometry.forDisplay(width, 960);
            check(one.left == 0 && one.right == width && one.width() == width && !JiYueGeometry.isFullSixK(one),
                    "single window " + width + " safely falls back");
        }
        JiYueGeometry.Bounds right = JiYueGeometry.forDisplay(4320, 960);
        check(right.left == 0 && right.width() == 4320 && !JiYueGeometry.isFullSixK(right),
                "logical 4320 panel fills safely without global offset");
        JiYueGeometry.Bounds guard = JiYueGeometry.forDisplay(-1, -2);
        check(guard.width() == 0 && guard.height() == 0, "invalid display shape cannot produce negative bounds");
        JiYueGeometry.Bounds shortPanel = JiYueGeometry.forDisplay(6480, 760);
        check(shortPanel.height() == 760, "display height is preserved");

        String h = "abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789";
        check(h.equals(UpdaterCore.lowerSha256(h.toUpperCase())), "checksum normalized lowercase");
        check(!UpdaterCore.isSha256("abc") && !UpdaterCore.isSha256(null), "malformed checksum rejected");
        String sums = "# comment\r\n" + h.toUpperCase() + " *ZkPlay-JiYue01.apk\r\n" + "0".repeat(64) + "  other.apk\r\n";
        check(h.equals(UpdaterCore.listedSha256(sums, "ZkPlay-JiYue01.apk")), "SHA256SUMS exact-name lookup with binary marker");
        check(UpdaterCore.listedSha256(sums, "ZkPlay-JiYue01-other.apk") == null, "suffix asset name cannot reuse checksum");
        check(UpdaterCore.listedSha256("garbage", "a.apk") == null, "malformed sums rejected");
        check(UpdaterCore.isSafeApkName("ZkPlay-JiYue01-0.4.6-jiyue01.1.apk"), "safe APK name accepted");
        check(!UpdaterCore.isSafeApkName("../evil.apk") && !UpdaterCore.isSafeApkName("a/b.apk") && !UpdaterCore.isSafeApkName("a.apk.exe"), "path traversal/extension tricks rejected");
        check(!UpdaterCore.isUpdate(46001, 46001) && UpdaterCore.isUpdate(46002, 46001), "versionCode must strictly increase");
        String base = UpdaterCore.WEB_ROOT + "/releases/download/v0.4.6-jiyue01.1/";
        check(UpdaterCore.isAllowedAssetUrl(base + "ZkPlay-JiYue01-0.4.6-jiyue01.1.apk", "ZkPlay-JiYue01-0.4.6-jiyue01.1.apk"), "own-release asset URL accepted");
        check(!UpdaterCore.isAllowedAssetUrl("https://github.com/mengkai0930-hub/DiPlay-JiYue01/releases/download/v/a.apk", "a.apk"), "DiPlay release URL rejected");
        check(!UpdaterCore.isAllowedAssetUrl(base + "evil.apk", "good.apk"), "asset name/manifest mismatch rejected");
        System.out.println("ALL PASS: " + passed + " assertions, 0 failures");
    }
}
