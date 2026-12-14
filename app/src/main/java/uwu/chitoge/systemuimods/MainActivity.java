package uwu.chitoge.systemuimods;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private final ExecutorService io = Executors.newSingleThreadExecutor();

    private Switch transparentSwitch;
    private Switch powerSwitch;
    private Switch hideStatusIconsSwitch;
    private Switch disableTimeoutSwitch;
    private Switch disableAutoDimSwitch;
    private TextView statusText;
    private TextView rootText;
    private TextView debugLogText;

    private boolean suppressCallbacks;
    private boolean rootAvailable;
    private boolean transparentEnabled;
    private boolean powerTakeover;
    private boolean hideStatusIcons = true;
    private boolean disableTimeout;
    private boolean disableAutoDim;
    private String lastDebugLog = "";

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

        TextView tileHint = new TextView(this);
        tileHint.setText("Quick Settings: add the “Transparent Lock” tile from the Edit tiles screen to toggle this feature without opening the app.");
        tileHint.setTextColor(Color.rgb(143, 190, 255));
        tileHint.setTextSize(13);
        LinearLayout.LayoutParams tileHintParams = params(-1, -2);
        tileHintParams.bottomMargin = dp(18);
        page.addView(tileHint, tileHintParams);

        LinearLayout mainCard = card();
        page.addView(mainCard, params(-1, -2));

        transparentSwitch = addSwitch(mainCard, "Transparent Lock");
        addDescription(mainCard,
                "ON: show the running app behind the secure Android lockscreen. OFF: use the normal Android lockscreen. This master switch automatically resets to OFF after every reboot; manually turn it ON when you want to use Transparent Lock.");
        addDivider(mainCard, 20, 18);

        powerSwitch = addSwitch(mainCard, "Take Over Power Button");
        addDescription(mainCard,
                "ON: first short press shows the transparent lockscreen without sleeping the display. A second press uses Android's native Power behavior to turn the display off and wake it normally.");

        LinearLayout appearanceCard = card();
        LinearLayout.LayoutParams appearanceParams = params(-1, -2);
        appearanceParams.topMargin = dp(18);
        page.addView(appearanceCard, appearanceParams);

        TextView appearanceTitle = sectionTitle("Lockscreen appearance & display");
        appearanceCard.addView(appearanceTitle);

        hideStatusIconsSwitch = addSwitch(appearanceCard, "Hide Top Status Bar Icons");
        addDescription(appearanceCard,
                "Hide the top lockscreen status row: carrier, clock/date, signal, Wi-Fi, battery, privacy and notification icons. The bottom white home/gesture indicator is not changed. Swipe-down still opens Quick Settings. This applies only while Transparent Lock is active.");
        addDivider(appearanceCard, 18, 16);

        disableTimeoutSwitch = addSwitch(appearanceCard, "Disable Lockscreen Timeout");
        addDescription(appearanceCard,
                "Keep the Keyguard window awake while Transparent Lock is active, preventing its normal idle screen timeout. Power can still turn the display off.");
        addDivider(appearanceCard, 18, 16);

        disableAutoDimSwitch = addSwitch(appearanceCard, "Disable Lockscreen Auto-Dim");
        addDescription(appearanceCard,
                "Best-effort window keep-awake behavior while locked. Android couples idle dim and screen timeout at the window level, so enabling this may also prevent timeout.");

        LinearLayout infoCard = card();
        LinearLayout.LayoutParams infoParams = params(-1, -2);
        infoParams.topMargin = dp(18);
        page.addView(infoCard, infoParams);

        TextView infoTitle = sectionTitle("Security behavior");
        infoCard.addView(infoTitle);

        TextView info = new TextView(this);
        info.setText("The module does not dismiss Keyguard or replace PIN, password, or pattern authentication. Touch input remains owned by SystemUI/Keyguard. Quick Settings swipe-down and the bottom home/gesture indicator are left intact; only top status-bar visuals and selected lockscreen decorations are hidden while Transparent Lock is active. Original services.jar and SystemUI.apk are not modified.");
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

        LinearLayout debugCard = card();
        LinearLayout.LayoutParams debugParams = params(-1, -2);
        debugParams.topMargin = dp(18);
        page.addView(debugCard, debugParams);

        debugCard.addView(sectionTitle("Debug log"));
        addDescription(debugCard,
                "Read the latest TransparentLock messages from system_server and SystemUI. Load this after reproducing a problem, then copy the log and send it with the bug report.");

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams buttonsParams = params(-1, -2);
        buttonsParams.topMargin = dp(12);
        debugCard.addView(buttons, buttonsParams);

        Button refreshLogsButton = new Button(this);
        refreshLogsButton.setText("Load debug log");
        buttons.addView(refreshLogsButton, new LinearLayout.LayoutParams(0, dp(48), 1f));

        Button copyLogsButton = new Button(this);
        copyLogsButton.setText("Copy log");
        LinearLayout.LayoutParams copyParams = new LinearLayout.LayoutParams(0, dp(48), 1f);
        copyParams.leftMargin = dp(8);
        buttons.addView(copyLogsButton, copyParams);

        debugLogText = new TextView(this);
        debugLogText.setText("No log loaded yet. Tap Load debug log after testing.");
        debugLogText.setTextColor(Color.rgb(190, 204, 222));
        debugLogText.setTextSize(10);
        debugLogText.setTypeface(Typeface.MONOSPACE);
        debugLogText.setTextIsSelectable(true);
        debugLogText.setPadding(dp(10), dp(10), dp(10), dp(10));
        debugLogText.setBackgroundColor(Color.rgb(9, 13, 21));
        ScrollView logScroll = new ScrollView(this);
        logScroll.setFillViewport(false);
        LinearLayout.LayoutParams logParams = params(-1, dp(280));
        logParams.topMargin = dp(10);
        debugCard.addView(logScroll, logParams);
        logScroll.addView(debugLogText, new android.view.ViewGroup.LayoutParams(-1, -2));

        refreshLogsButton.setOnClickListener(v -> loadDebugLogs());
        copyLogsButton.setOnClickListener(v -> copyDebugLogs());

        TextView footer = new TextView(this);
        footer.setText("Package: uwu.chitoge.systemuimods · v0.4.8 · Vector / LibXposed API 102");
        footer.setTextColor(Color.rgb(119, 133, 153));
        footer.setTextSize(11);
        footer.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams footerParams = params(-1, -2);
        footerParams.topMargin = dp(22);
        page.addView(footer, footerParams);

        transparentSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (suppressCallbacks || !rootAvailable) return;
            saveValue(SettingsKeys.ENABLED, checked);
        });
        powerSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (suppressCallbacks || !rootAvailable) return;
            saveValue(SettingsKeys.POWER_TAKEOVER, checked);
        });
        hideStatusIconsSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (suppressCallbacks || !rootAvailable) return;
            saveValue(SettingsKeys.HIDE_STATUS_ICONS, checked);
        });
        disableTimeoutSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (suppressCallbacks || !rootAvailable) return;
            saveValue(SettingsKeys.DISABLE_LOCKSCREEN_TIMEOUT, checked);
        });
        disableAutoDimSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (suppressCallbacks || !rootAvailable) return;
            saveValue(SettingsKeys.DISABLE_LOCKSCREEN_AUTO_DIM, checked);
        });

        setContentView(scroll);
    }

    private Switch addSwitch(LinearLayout parent, String label) {
        Switch control = new Switch(this);
        control.setText(label);
        control.setTextColor(Color.WHITE);
        control.setTextSize(16);
        parent.addView(control, params(-1, -2));
        return control;
    }

    private void addDescription(LinearLayout parent, String message) {
        TextView description = new TextView(this);
        description.setText(message);
        description.setTextColor(Color.rgb(173, 185, 202));
        description.setTextSize(13);
        LinearLayout.LayoutParams descriptionParams = params(-1, -2);
        descriptionParams.topMargin = dp(7);
        parent.addView(description, descriptionParams);
    }

    private void addDivider(LinearLayout parent, int top, int bottom) {
        View divider = new View(this);
        divider.setBackgroundColor(Color.rgb(55, 66, 84));
        LinearLayout.LayoutParams dividerParams = params(-1, dp(1));
        dividerParams.topMargin = dp(top);
        dividerParams.bottomMargin = dp(bottom);
        parent.addView(divider, dividerParams);
    }

    private TextView sectionTitle(String label) {
        TextView title = new TextView(this);
        title.setText(label);
        title.setTextColor(Color.WHITE);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setTextSize(15);
        return title;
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
                            ? "Grant root access to TransparentLock Control in your root manager, then reopen this app."
                            : snapshot.error);
                    setControlsEnabled(false);
                    return;
                }

                transparentEnabled = snapshot.enabled;
                powerTakeover = snapshot.powerTakeover;
                hideStatusIcons = snapshot.hideStatusIcons;
                disableTimeout = snapshot.disableLockscreenTimeout;
                disableAutoDim = snapshot.disableLockscreenAutoDim;
                rootText.setText("Root: granted · settings connected");
                updateControlState();
                statusText.setText(statusSummary());
            });
        });
    }

    private void saveValue(String key, boolean value) {
        setControlsEnabled(false);
        statusText.setText("Saving setting…");
        io.execute(() -> {
            RootShell.Result result = RootShell.writeBoolean(key, value);
            runOnUiThread(() -> {
                if (!result.isSuccess()) {
                    updateControlState();
                    statusText.setText("Could not save setting: " + result.output.trim());
                    return;
                }
                setLocalValue(key, value);
                updateControlState();
                statusText.setText(statusSummary());
            });
        });
    }

    private void setLocalValue(String key, boolean value) {
        if (SettingsKeys.ENABLED.equals(key)) transparentEnabled = value;
        else if (SettingsKeys.POWER_TAKEOVER.equals(key)) powerTakeover = value;
        else if (SettingsKeys.HIDE_STATUS_ICONS.equals(key)) hideStatusIcons = value;
        else if (SettingsKeys.DISABLE_LOCKSCREEN_TIMEOUT.equals(key)) disableTimeout = value;
        else if (SettingsKeys.DISABLE_LOCKSCREEN_AUTO_DIM.equals(key)) disableAutoDim = value;
    }

    private String statusSummary() {
        if (!transparentEnabled) return "Transparent Lock is OFF. Android lockscreen behavior is normal. It must be enabled manually after each reboot.";
        return "Transparent Lock is ON · Power takeover=" + powerTakeover
                + " · Hide status indicators=" + hideStatusIcons
                + " · Disable timeout=" + disableTimeout
                + " · Disable auto-dim=" + disableAutoDim;
    }

    private void updateControlState() {
        suppressCallbacks = true;
        transparentSwitch.setChecked(transparentEnabled);
        powerSwitch.setChecked(powerTakeover);
        hideStatusIconsSwitch.setChecked(hideStatusIcons);
        disableTimeoutSwitch.setChecked(disableTimeout);
        disableAutoDimSwitch.setChecked(disableAutoDim);
        suppressCallbacks = false;

        setControlsEnabled(rootAvailable);
        boolean featureControlsEnabled = rootAvailable && transparentEnabled;
        setFeatureSwitchEnabled(powerSwitch, featureControlsEnabled);
        setFeatureSwitchEnabled(hideStatusIconsSwitch, featureControlsEnabled);
        setFeatureSwitchEnabled(disableTimeoutSwitch, featureControlsEnabled);
        setFeatureSwitchEnabled(disableAutoDimSwitch, featureControlsEnabled);
    }

    private void setFeatureSwitchEnabled(Switch control, boolean enabled) {
        control.setEnabled(enabled);
        control.setAlpha(enabled ? 1f : 0.45f);
    }

    private void setControlsEnabled(boolean enabled) {
        if (transparentSwitch != null) transparentSwitch.setEnabled(enabled);
        if (powerSwitch != null) powerSwitch.setEnabled(enabled && transparentEnabled);
        if (hideStatusIconsSwitch != null) hideStatusIconsSwitch.setEnabled(enabled && transparentEnabled);
        if (disableTimeoutSwitch != null) disableTimeoutSwitch.setEnabled(enabled && transparentEnabled);
        if (disableAutoDimSwitch != null) disableAutoDimSwitch.setEnabled(enabled && transparentEnabled);
    }

    private void loadDebugLogs() {
        if (!rootAvailable) {
            Toast.makeText(this, "Root access is required to read system logs.", Toast.LENGTH_SHORT).show();
            return;
        }
        debugLogText.setText("Loading TransparentLock logcat…");
        io.execute(() -> {
            RootShell.Result result = RootShell.readDebugLog();
            runOnUiThread(() -> {
                if (!result.isSuccess()) {
                    lastDebugLog = "Log read failed (exit " + result.exitCode + ")\n" + result.output;
                } else if (result.output.trim().isEmpty()) {
                    lastDebugLog = "No TransparentLock messages found. Reproduce the issue, then load the log again.";
                } else {
                    lastDebugLog = result.output;
                }
                debugLogText.setText(lastDebugLog);
                Toast.makeText(this, "Debug log loaded", Toast.LENGTH_SHORT).show();
            });
        });
    }

    private void copyDebugLogs() {
        if (lastDebugLog == null || lastDebugLog.isEmpty()) {
            Toast.makeText(this, "Load the debug log first.", Toast.LENGTH_SHORT).show();
            return;
        }
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText("TransparentLock debug log", lastDebugLog));
            Toast.makeText(this, "Debug log copied", Toast.LENGTH_SHORT).show();
        }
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
