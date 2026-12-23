package com.zkplay.jiyue;

import android.app.Activity;
import android.app.ActivityOptions;
import android.content.Context;
import android.content.Intent;
import android.graphics.Point;
import android.graphics.Rect;
import android.os.Build;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Display;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;

import java.util.WeakHashMap;

/**
 * ZkPlay JiYue 01 display bridge. It only adjusts the app's own top-level
 * Window / launch bounds. It never changes media buffers, codecs, surfaces,
 * audio focus, media sessions, or any vehicle signal.
 */
public final class JiYueRuntime {
    public static final String TAG = "ZkPlayJiYue";
    public static final String UPDATE_AUTHORITY = "com.zkplay.zcar.jiyue-update";
    private static final WeakHashMap<Activity, String> LAST_APPLIED = new WeakHashMap<>();

    private JiYueRuntime() {}

    public static final class DisplayShape {
        public final int width;
        public final int height;
        public final String source;

        DisplayShape(int width, int height, String source) {
            this.width = width;
            this.height = height;
            this.source = source;
        }
    }

    /** Read only the native display size. Does not log per frame or touch graphics buffers. */
    public static DisplayShape displayShape(Context context) {
        WindowManager wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        int width = 0;
        int height = 0;
        String source = "unavailable";
        if (wm != null) {
            if (Build.VERSION.SDK_INT >= 30) {
                try {
                    Rect b = wm.getMaximumWindowMetrics().getBounds();
                    width = b.width();
                    height = b.height();
                    source = "maximum-window-metrics";
                } catch (RuntimeException ignored) {}
            }
            if (wm != null && Build.VERSION.SDK_INT >= 23) {
                try {
                    // getDefaultDisplay/getMode work on API 23+ including API 24-29;
                    // Activity.getDisplay() itself is only available from API 30.
                    Display d = wm.getDefaultDisplay();
                    if (d != null && d.getMode() != null) {
                        Display.Mode mode = d.getMode();
                        int pw = mode.getPhysicalWidth();
                        int ph = mode.getPhysicalHeight();
                        if (pw > 0 && ph > 0) {
                            width = pw;
                            height = ph;
                            source = "display-mode";
                        }
                    }
                } catch (RuntimeException ignored) {}
            }
            if (width <= 0 || height <= 0) {
                try {
                    Point p = new Point();
                    wm.getDefaultDisplay().getRealSize(p);
                    width = p.x;
                    height = p.y;
                    source = "default-display-real-size";
                } catch (RuntimeException ignored) {}
            }
            if (width <= 0 || height <= 0) {
                DisplayMetrics dm = context.getResources().getDisplayMetrics();
                width = dm.widthPixels;
                height = dm.heightPixels;
                source = "display-metrics";
            }
        }
        return new DisplayShape(width, height, source);
    }

    public static JiYueGeometry.Bounds requestedBounds(Context context) {
        DisplayShape s = displayShape(context);
        return JiYueGeometry.forDisplay(s.width, s.height);
    }

    /**
     * Called only on lifecycle transitions by the patched ZkPlay activities.
     * Window flags are preserved; full screen is never forced and system bars are not hidden.
     */
    public static void applyActivityWindow(Activity activity) {
        if (activity == null || activity.isFinishing()) return;
        try {
            DisplayShape shape = displayShape(activity);
            JiYueGeometry.Bounds bounds = JiYueGeometry.forDisplay(shape.width, shape.height);
            Window window = activity.getWindow();
            if (window == null) return;
            WindowManager.LayoutParams lp = window.getAttributes();
            lp.x = bounds.left;
            lp.y = bounds.top;
            lp.width = bounds.width();
            lp.height = bounds.height();
            lp.gravity = Gravity.TOP | Gravity.START;
            window.setAttributes(lp);
            View decor = window.getDecorView();
            if (decor != null) decor.requestLayout();
            String state = shape.source + " " + shape.width + "x" + shape.height + " mode="
                    + (JiYueGeometry.isFullSixK(bounds) ? "jiyue01-2+3" : "safe-fallback/current-display")
                    + " requested=" + bounds;
            synchronized (LAST_APPLIED) {
                if (!state.equals(LAST_APPLIED.get(activity))) {
                    LAST_APPLIED.put(activity, state);
                    android.util.Log.i(TAG, activity.getClass().getSimpleName() + " " + state);
                }
            }
        } catch (RuntimeException | LinkageError e) {
            // OEM may refuse the request. Keep the current ZkPlay window untouched rather than crash.
            android.util.Log.w(TAG, "Window bounds request ignored: " + e.getClass().getSimpleName());
        }
    }

    /** Replacement for OwnScreenStart's first startActivity call, only for projection hosts. */
    public static void startOwnScreen(Activity activity, Intent intent) {
        String className = intent != null && intent.getComponent() != null
                ? intent.getComponent().getClassName() : "";
        boolean projectionHost = "com.shilapi.xcertplay.CarPlayHostActivity".equals(className)
                || "com.shilapi.xcertplay.SameTaskCarPlayHostActivity".equals(className);
        if (!projectionHost || Build.VERSION.SDK_INT < 24) {
            activity.startActivity(intent);
            return;
        }
        JiYueGeometry.Bounds b = requestedBounds(activity);
        try {
            ActivityOptions options = ActivityOptions.makeBasic();
            options.setLaunchBounds(new Rect(b.left, b.top, b.right, b.bottom));
            activity.startActivity(intent, options.toBundle());
        } catch (RuntimeException | LinkageError e) {
            android.util.Log.w(TAG, "Launch bounds refused, using standard start: " + e.getClass().getSimpleName());
            activity.startActivity(intent);
        }
    }

    public static String diagnosticSummary(Context context) {
        DisplayShape shape = displayShape(context);
        JiYueGeometry.Bounds b = JiYueGeometry.forDisplay(shape.width, shape.height);
        java.util.Locale locale = java.util.Locale.ROOT;
        return String.format(locale, "检测到的画布: %dx%d（%s）%n请求窗口: %s%n%s", shape.width, shape.height,
                shape.source, b.toString(), JiYueGeometry.isFullSixK(b)
                        ? "模式: 极越01 第2、3屏（x=2160..6480）" : "模式: 单窗安全回退（不越出当前画布）");
    }
}
