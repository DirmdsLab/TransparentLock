package uwu.chitoge.systemuimods;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private final ExecutorService io = Executors.newSingleThreadExecutor();

    private Switch transparentSwitch;
    private Switch powerSwitch;
    private Switch timeoutSwitch;
    private Switch autoDimSwitch;
    private TextView statusText;
    private TextView rootText;
    private boolean suppressCallbacks;
    private boolean rootAvailable;
    private boolean transparentEnabled;
    private boolean powerTakeover;
    private boolean disableLockscreenTimeout = true;
    private boolean disableLockscreenAutoDim = true;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(Color.rgb(13, 18, 29));
        getWindow().setNavigationBarColor(Color.rgb(13, 18, 29));
        getWindow().getDecorView().setSystemUiVisibility(0);
        buildUi();
        loadSettings();
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Color.rgb(13, 18, 29));

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(22), dp(28), dp(22), dp(28));
        scroll.addView(page);

        TextView title = new TextView(this);
        title.setText("TransparentLock");
        title.setTextColor(Color.WHITE);
        title.setTextSize(28);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        page.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("System-level lockscreen behavior");
        subtitle.setTextColor(Color.rgb(165, 177, 196));
        subtitle.setTextSize(14);
        LinearLayout.LayoutParams subtitleParams = params(-1, -2);
        subtitleParams.topMargin = dp(5);
        subtitleParams.bottomMargin = dp(24);
        page.addView(subtitle, subtitleParams);

        LinearLayout mainCard = card();
        page.addView(mainCard, params(-1, -2));

        transparentSwitch = addSwitch(mainCard, "Transparent Lock", 17);
        addDescription(mainCard,
                "ON: keep the running app visible behind the secure Android lockscreen. OFF: use the normal Android lockscreen.", 8);
        addDivider(mainCard, 20, 18);

        powerSwitch = addSwitch(mainCard, "Take Over Power Button", 16);
        addDescription(mainCard,
                "ON: first short press shows the transparent lockscreen without turning the display off. The next short press uses Android's normal screen-off path.", 8);
        addDivider(mainCard, 20, 18);

        timeoutSwitch = addSwitch(mainCard, "Disable Lockscreen Timeout", 16);
        addDescription(mainCard,
                "Keep the display awake while the transparent lockscreen is visible. The Power button can still turn the display off.", 8);
        addDivider(mainCard, 18, 16);

        autoDimSwitch = addSwitch(mainCard, "Disable Lockscreen Auto-Dim", 16);
        addDescription(mainCard,
                "Prevent the inactivity dim phase while the transparent lockscreen is visible. This does not disable ambient-light-sensor brightness changes.", 8);

        LinearLayout infoCard = card();
        LinearLayout.LayoutParams infoParams = params(-1, -2);
        infoParams.topMargin = dp(18);
        page.addView(infoCard, infoParams);

        TextView infoTitle = new TextView(this);
        infoTitle.setText("Security and media behavior");
        infoTitle.setTextColor(Color.WHITE);
        infoTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        infoTitle.setTextSize(15);
        infoCard.addView(infoTitle);

        TextView info = new TextView(this);
        info.setText("PIN, password, and pattern authentication remain native Android Keyguard. The module does not dismiss Keyguard or forward touches to the app behind it. When the panel is off, a temporary partial CPU wake lock can help background media continuity, but Android/vendor power policy and app-specific screen-off handling can still affect playback.");
        info.setTextColor(Color.rgb(173, 185, 202));
        info.setTextSize(13);
        LinearLayout.LayoutParams infoTextParams = params(-1, -2);
        infoTextParams.topMargin = dp(8);
        infoCard.addView(info, infoTextParams);

        LinearLayout statusCard = card();
        LinearLayout.LayoutParams statusParams = params(-1, -2);
        statusParams.topMargin = dp(18);
        page.addView(statusCard, statusParams);

        rootText = new TextView(this);
        rootText.setText("Checking root access…");
        rootText.setTextColor(Color.rgb(194, 205, 220));
        rootText.setTextSize(13);
        statusCard.addView(rootText);

        statusText = new TextView(this);
        statusText.setText("Loading settings…");
        statusText.setTextColor(Color.rgb(143, 190, 255));
        statusText.setTextSize(13);
        LinearLayout.LayoutParams statusTextParams = params(-1, -2);
        statusTextParams.topMargin = dp(8);
        statusCard.addView(statusText, statusTextParams);

        TextView footer = new TextView(this);
        footer.setText("Infinix X1101B · LineageOS GSI 23.2 / Android 16 · Vector / LibXposed API 102");
        footer.setTextColor(Color.rgb(119, 133, 153));
        footer.setTextSize(11);
        footer.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams footerParams = params(-1, -2);
        footerParams.topMargin = dp(22);
        page.addView(footer, footerParams);

        transparentSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (!suppressCallbacks && rootAvailable) saveValue(SettingsKeys.ENABLED, checked);
        });
        powerSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (!suppressCallbacks && rootAvailable) saveValue(SettingsKeys.POWER_TAKEOVER, checked);
        });
        timeoutSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (!suppressCallbacks && rootAvailable) saveValue(SettingsKeys.DISABLE_LOCKSCREEN_TIMEOUT, checked);
        });
        autoDimSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (!suppressCallbacks && rootAvailable) saveValue(SettingsKeys.DISABLE_LOCKSCREEN_AUTO_DIM, checked);
        });

        setContentView(scroll);
    }

    private Switch addSwitch(LinearLayout parent, String label, int textSize) {
        Switch control = new Switch(this);
        control.setText(label);
        control.setTextColor(Color.WHITE);
        control.setTextSize(textSize);
        parent.addView(control, params(-1, -2));
        return control;
    }

    private void addDescription(LinearLayout parent, String text, int topMargin) {
        TextView description = new TextView(this);
        description.setText(text);
        description.setTextColor(Color.rgb(173, 185, 202));
        description.setTextSize(13);
        LinearLayout.LayoutParams descriptionParams = params(-1, -2);
        descriptionParams.topMargin = dp(topMargin);
        parent.addView(description, descriptionParams);
    }

    private void addDivider(LinearLayout parent, int topMargin, int bottomMargin) {
        View divider = new View(this);
        divider.setBackgroundColor(Color.rgb(55, 66, 84));
        LinearLayout.LayoutParams dividerParams = params(-1, dp(1));
        dividerParams.topMargin = dp(topMargin);
        dividerParams.bottomMargin = dp(bottomMargin);
        parent.addView(divider, dividerParams);
    }

    private void loadSettings() {
        setControlsEnabled(false);
        statusText.setText("Reading settings through su…");
        io.execute(() -> {
            RootShell.SettingsSnapshot snapshot = RootShell.readSettings();
            runOnUiThread(() -> {
                rootAvailable = snapshot.root;
                if (!snapshot.root) {
                    rootText.setText("Root: unavailable");
                    statusText.setText(snapshot.error.isEmpty()
                            ? "Grant root access to TransparentLock Control in Magisk, then reopen this app."
                            : snapshot.error);
                    setControlsEnabled(false);
                    return;
                }

                transparentEnabled = snapshot.enabled;
                powerTakeover = snapshot.powerTakeover;
                disableLockscreenTimeout = snapshot.disableLockscreenTimeout;
                disableLockscreenAutoDim = snapshot.disableLockscreenAutoDim;
                syncSwitches();
                rootText.setText("Root: granted · settings connected");
                updateControlState();
                statusText.setText(transparentEnabled
                        ? "Transparent Lock is ON. Settings are read by the runtime hooks."
                        : "Transparent Lock is OFF. Android lockscreen behavior is normal.");
            });
        });
    }

    private void saveValue(String key, boolean value) {
        boolean previous = currentValue(key);
        setControlsEnabled(false);
        statusText.setText("Saving setting…");
        io.execute(() -> {
            RootShell.Result result = RootShell.writeBoolean(key, value);
            runOnUiThread(() -> {
                if (!result.isSuccess()) {
                    setLocalValue(key, previous);
                    syncSwitches();
                    statusText.setText("Could not save setting: " + result.output.trim());
                    updateControlState();
                    return;
                }

                setLocalValue(key, value);
                updateControlState();
                statusText.setText(buildStatusText(key, value));
            });
        });
    }

    private boolean currentValue(String key) {
        if (SettingsKeys.ENABLED.equals(key)) return transparentEnabled;
        if (SettingsKeys.POWER_TAKEOVER.equals(key)) return powerTakeover;
        if (SettingsKeys.DISABLE_LOCKSCREEN_TIMEOUT.equals(key)) return disableLockscreenTimeout;
        if (SettingsKeys.DISABLE_LOCKSCREEN_AUTO_DIM.equals(key)) return disableLockscreenAutoDim;
        return false;
    }

    private void setLocalValue(String key, boolean value) {
        if (SettingsKeys.ENABLED.equals(key)) transparentEnabled = value;
        else if (SettingsKeys.POWER_TAKEOVER.equals(key)) powerTakeover = value;
        else if (SettingsKeys.DISABLE_LOCKSCREEN_TIMEOUT.equals(key)) disableLockscreenTimeout = value;
        else if (SettingsKeys.DISABLE_LOCKSCREEN_AUTO_DIM.equals(key)) disableLockscreenAutoDim = value;
    }

    private String buildStatusText(String key, boolean value) {
        if (SettingsKeys.ENABLED.equals(key)) {
            return value ? "Transparent Lock enabled. Runtime hooks will apply while Keyguard is showing."
                    : "Transparent Lock disabled. Android lockscreen behavior is normal.";
        }
        if (SettingsKeys.POWER_TAKEOVER.equals(key)) {
            return value ? "Power takeover ON. First press locks; second press uses native screen-off behavior."
                    : "Power takeover OFF. The Power button uses Android's normal behavior.";
        }
        if (SettingsKeys.DISABLE_LOCKSCREEN_TIMEOUT.equals(key)) {
            return value ? "Lockscreen timeout disabled while Transparent Lock is active."
                    : "Lockscreen timeout uses the Android setting.";
        }
        return value ? "Lockscreen inactivity auto-dim disabled while Transparent Lock is active."
                : "Lockscreen auto-dim uses the Android setting.";
    }

    private void syncSwitches() {
        suppressCallbacks = true;
        transparentSwitch.setChecked(transparentEnabled);
        powerSwitch.setChecked(powerTakeover);
        timeoutSwitch.setChecked(disableLockscreenTimeout);
        autoDimSwitch.setChecked(disableLockscreenAutoDim);
        suppressCallbacks = false;
    }

    private void updateControlState() {
        syncSwitches();
        setControlsEnabled(rootAvailable);
    }

    private void setControlsEnabled(boolean enabled) {
        if (transparentSwitch != null) transparentSwitch.setEnabled(enabled);
        if (powerSwitch != null) powerSwitch.setEnabled(enabled && transparentEnabled);
        if (timeoutSwitch != null) timeoutSwitch.setEnabled(enabled && transparentEnabled);
        if (autoDimSwitch != null) autoDimSwitch.setEnabled(enabled && transparentEnabled);
        if (powerSwitch != null) powerSwitch.setAlpha(transparentEnabled ? 1f : 0.45f);
        if (timeoutSwitch != null) timeoutSwitch.setAlpha(transparentEnabled ? 1f : 0.45f);
        if (autoDimSwitch != null) autoDimSwitch.setAlpha(transparentEnabled ? 1f : 0.45f);
    }

    private LinearLayout card() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(18), dp(18), dp(18), dp(18));
        GradientDrawable background = new GradientDrawable();
        background.setColor(Color.rgb(26, 35, 50));
        background.setCornerRadius(dp(18));
        background.setStroke(dp(1), Color.rgb(48, 62, 82));
        layout.setBackground(background);
        return layout;
    }

    private LinearLayout.LayoutParams params(int width, int height) {
        return new LinearLayout.LayoutParams(width, height);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        io.shutdownNow();
    }
}
