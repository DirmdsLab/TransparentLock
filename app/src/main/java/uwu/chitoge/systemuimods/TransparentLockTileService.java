package uwu.chitoge.systemuimods;

import android.database.ContentObserver;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.util.Log;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/** Quick Settings master switch for TransparentLock. */
public final class TransparentLockTileService extends TileService {
    private static final String TAG = "TransparentLock";
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "TransparentLock-QSTile");
        thread.setDaemon(true);
        return thread;
    });
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private final AtomicBoolean operationInProgress = new AtomicBoolean(false);
    private final AtomicBoolean refreshInProgress = new AtomicBoolean(false);
    private ContentObserver settingsObserver;
    private volatile boolean listening;

    @Override
    public void onStartListening() {
        super.onStartListening();
        listening = true;
        registerSettingsObserver();
        refreshTile("start_listening");
    }

    @Override
    public void onStopListening() {
        listening = false;
        unregisterSettingsObserver();
        super.onStopListening();
    }

    @Override
    public void onClick() {
        super.onClick();
        if (!operationInProgress.compareAndSet(false, true)) {
            Log.i(TAG, "QS_TILE_CLICK_IGNORED reason=operation_in_progress");
            return;
        }

        showTile(Tile.STATE_UNAVAILABLE, "Switching…");
        IO.execute(() -> {
            boolean rootAvailable = false;
            boolean enabled = false;
            String subtitle;
            try {
                RootShell.SettingsSnapshot before = RootShell.readSettings();
                rootAvailable = before.root;
                if (!before.root) {
                    subtitle = "Open app to grant root";
                    Log.w(TAG, "QS_TILE_TOGGLE_FAILED reason=root_unavailable detail=" + before.error);
                } else {
                    boolean target = !before.enabled;
                    RootShell.Result write = RootShell.writeBoolean(SettingsKeys.ENABLED, target);
                    RootShell.SettingsSnapshot after = RootShell.readSettings();
                    rootAvailable = after.root;
                    enabled = after.root && after.enabled;
                    boolean confirmed = write.isSuccess() && after.root && after.enabled == target;
                    if (confirmed) {
                        subtitle = target ? "ON · Transparent Lock" : "OFF · Normal lockscreen";
                        Log.i(TAG, "QS_TILE_TOGGLE_SUCCESS enabled=" + target);
                    } else {
                        subtitle = after.root ? "Could not change state" : "Root unavailable";
                        Log.e(TAG, "QS_TILE_TOGGLE_FAILED target=" + target
                                + " writeExit=" + write.exitCode
                                + " writeOutput=" + write.output
                                + " readBackEnabled=" + after.enabled
                                + " readBackRoot=" + after.root);
                    }
                }
            } catch (Throwable error) {
                subtitle = "Toggle failed · check log";
                Log.e(TAG, "QS_TILE_TOGGLE_EXCEPTION", error);
            }

            final boolean finalRootAvailable = rootAvailable;
            final boolean finalEnabled = enabled;
            final String finalSubtitle = subtitle;
            MAIN.post(() -> {
                operationInProgress.set(false);
                if (finalRootAvailable) {
                    showTile(finalEnabled ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE, finalSubtitle);
                } else {
                    showTile(Tile.STATE_UNAVAILABLE, finalSubtitle);
                }
            });
        });
    }

    private void registerSettingsObserver() {
        if (settingsObserver != null) return;
        try {
            settingsObserver = new ContentObserver(MAIN) {
                @Override
                public void onChange(boolean selfChange) {
                    refreshTile("settings_observer");
                }
            };
            getContentResolver().registerContentObserver(
                    Settings.Global.getUriFor(SettingsKeys.ENABLED), false, settingsObserver);
            Log.i(TAG, "QS_TILE_SETTINGS_OBSERVER_REGISTERED");
        } catch (Throwable error) {
            settingsObserver = null;
            Log.w(TAG, "QS_TILE_SETTINGS_OBSERVER_FAILED", error);
        }
    }

    private void unregisterSettingsObserver() {
        if (settingsObserver == null) return;
        try {
            getContentResolver().unregisterContentObserver(settingsObserver);
        } catch (Throwable error) {
            Log.w(TAG, "QS_TILE_SETTINGS_OBSERVER_UNREGISTER_FAILED", error);
        }
        settingsObserver = null;
    }

    private void refreshTile(String source) {
        if (!listening || operationInProgress.get()
                || !refreshInProgress.compareAndSet(false, true)) return;
        IO.execute(() -> {
            boolean rootAvailable = false;
            boolean enabled = false;
            String subtitle;
            try {
                RootShell.SettingsSnapshot snapshot = RootShell.readSettings();
                rootAvailable = snapshot.root;
                enabled = snapshot.root && snapshot.enabled;
                subtitle = snapshot.root
                        ? (enabled ? "ON · Transparent Lock" : "OFF · Normal lockscreen")
                        : "Open app to grant root";
                Log.i(TAG, "QS_TILE_STATE source=" + source
                        + " root=" + rootAvailable + " enabled=" + enabled);
            } catch (Throwable error) {
                subtitle = "Unable to read state";
                Log.e(TAG, "QS_TILE_REFRESH_EXCEPTION source=" + source, error);
            }

            final boolean finalRootAvailable = rootAvailable;
            final boolean finalEnabled = enabled;
            final String finalSubtitle = subtitle;
            MAIN.post(() -> {
                refreshInProgress.set(false);
                if (!listening || operationInProgress.get()) return;
                if (finalRootAvailable) {
                    showTile(finalEnabled ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE, finalSubtitle);
                } else {
                    showTile(Tile.STATE_UNAVAILABLE, finalSubtitle);
                }
            });
        });
    }

    private void showTile(int state, String subtitle) {
        Tile tile = getQsTile();
        if (tile == null) return;
        try {
            tile.setLabel("Transparent Lock");
            tile.setSubtitle(subtitle);
            tile.setIcon(Icon.createWithResource(this, R.drawable.ic_qs_transparent_lock));
            tile.setState(state);
            if (Build.VERSION.SDK_INT >= 30) tile.setStateDescription(subtitle);
            tile.updateTile();
        } catch (Throwable error) {
            Log.e(TAG, "QS_TILE_UPDATE_FAILED state=" + state + " subtitle=" + subtitle, error);
        }
    }
}
