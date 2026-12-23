package com.zkplay.jiyue;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.util.Log;

import kmp.buquee.simo.companion.sdk.AdapterClient;
import kmp.buquee.simo.companion.sdk.Wire;

/**
 * Discovery anchor and process-wide, Adapter-only Simo Companion 1.2.1 client.
 *
 * Deliberately advertises capabilities=0: no appearance, theme, opacity,
 * diagnostics, lifecycle, fullscreen, lyrics, playback or audio-focus claims.
 * ZkPlay's existing stream stays the sole owner of every frame and every sound.
 */
public final class SimoAdapterService extends Service {
    private static final String TAG = "ZkPlayJiYue-Simo";
    private static final String CACHE_NAME = "zkplay_jiyue_simo_adapter_v1";
    private static final int CAPABILITIES = 0;
    private static boolean started;
    private static HandlerThread workerThread;
    private static Handler worker;
    private static AdapterClient client;

    @Override
    public void onCreate() {
        super.onCreate();
        ensureStarted(getApplicationContext());
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    public static synchronized void ensureStarted(Context context) {
        if (started) return;
        started = true;
        final Context app = context.getApplicationContext();
        workerThread = new HandlerThread("zkplay-jiyue-simo");
        workerThread.start();
        worker = new Handler(workerThread.getLooper());
        final AdapterClient.Listener listener = new AdapterClient.Listener() {
            @Override public void policy(Bundle policy, boolean cached) {
                // capabilities=0: this app does not consume Host appearance policy.
            }

            @Override public void diagnostics(Bundle policy, boolean cached) {
                // capabilities=0: no shared diagnostics log endpoint is claimed.
            }

            @Override public void lifecycle(String id, String command, Bundle args) {
                Bundle detail = new Bundle();
                detail.putString("reason", "unsupported_command");
                if (client != null) client.acknowledge(id, Wire.ResultCode.DENIED, detail);
            }

            @Override public void failure(String reason) {
                Log.w(TAG, "adapter failure=" + reason);
            }
        };
        client = new AdapterClient(app, worker, Wire.CompanionProtocol.HOST_PACKAGE,
                CAPABILITIES, CACHE_NAME, listener);
        worker.post(new Runnable() {
            @Override public void run() {
                Log.i(TAG, "Adapter-only connect protocol=" + Wire.CompanionProtocol.VERSION
                        + " capabilities=" + CAPABILITIES);
                client.connect();
            }
        });
    }
}
