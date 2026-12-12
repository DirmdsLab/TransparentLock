package id.asdadasd.transparentlock;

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
    private TextView statusText;
    private TextView rootText;
    private boolean suppressCallbacks;
    private boolean rootAvailable;
    private boolean transparentEnabled;
    private boolean powerTakeover;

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

        transparentSwitch = new Switch(this);
        transparentSwitch.setText("Transparent Lock");
        transparentSwitch.setTextColor(Color.WHITE);
        transparentSwitch.setTextSize(17);
        mainCard.addView(transparentSwitch, params(-1, -2));

        TextView mainDescription = new TextView(this);
        mainDescription.setText("ON: show the running app behind the secure Android lockscreen. OFF: use the normal Android lockscreen.");
        mainDescription.setTextColor(Color.rgb(173, 185, 202));
        mainDescription.setTextSize(13);
        LinearLayout.LayoutParams descParams = params(-1, -2);
        descParams.topMargin = dp(8);
        mainCard.addView(mainDescription, descParams);

        View divider = new View(this);
        divider.setBackgroundColor(Color.rgb(55, 66, 84));
        LinearLayout.LayoutParams dividerParams = params(-1, dp(1));
        dividerParams.topMargin = dp(20);
        dividerParams.bottomMargin = dp(18);
        mainCard.addView(divider, dividerParams);

        powerSwitch = new Switch(this);
        powerSwitch.setText("Take Over Power Button");
        powerSwitch.setTextColor(Color.WHITE);
        powerSwitch.setTextSize(16);
        mainCard.addView(powerSwitch, params(-1, -2));

        TextView powerDescription = new TextView(this);
        powerDescription.setText("ON: first short press locks without turning the display off; the next short press while locked turns the display off. OFF: Power behaves normally.");
        powerDescription.setTextColor(Color.rgb(173, 185, 202));
        powerDescription.setTextSize(13);
        LinearLayout.LayoutParams powerDescParams = params(-1, -2);
        powerDescParams.topMargin = dp(8);
        mainCard.addView(powerDescription, powerDescParams);

        LinearLayout infoCard = card();
        LinearLayout.LayoutParams infoParams = params(-1, -2);
        infoParams.topMargin = dp(18);
        page.addView(infoCard, infoParams);

        TextView infoTitle = new TextView(this);
        infoTitle.setText("Security behavior");
        infoTitle.setTextColor(Color.WHITE);
        infoTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        infoTitle.setTextSize(15);
        infoCard.addView(infoTitle);

        TextView info = new TextView(this);
        info.setText("The module does not dismiss Keyguard or replace PIN, password, or pattern authentication. Touch input remains owned by SystemUI/Keyguard. The original services.jar and SystemUI.apk are not modified.");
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
        footer.setText("Target profile: Infinix X1101B · LineageOS GSI 23.2 / Android 16 · Vector / LibXposed API 102");
        footer.setTextColor(Color.rgb(119, 133, 153));
        footer.setTextSize(11);
        footer.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams footerParams = params(-1, -2);
        footerParams.topMargin = dp(22);
        page.addView(footer, footerParams);

        transparentSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (suppressCallbacks || !rootAvailable) return;
            saveValue(SettingsKeys.ENABLED, checked, true);
        });
        powerSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (suppressCallbacks || !rootAvailable) return;
            saveValue(SettingsKeys.POWER_TAKEOVER, checked, false);
        });

        setContentView(scroll);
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
                suppressCallbacks = true;
                transparentSwitch.setChecked(transparentEnabled);
                powerSwitch.setChecked(powerTakeover);
                suppressCallbacks = false;
                rootText.setText("Root: granted · settings connected");
                updateControlState();
                statusText.setText(transparentEnabled
                        ? "Transparent Lock is ON. Runtime hooks read changes automatically."
                        : "Transparent Lock is OFF. Android lockscreen behavior is normal.");
            });
        });
    }

    private void saveValue(String key, boolean value, boolean masterSwitch) {
        setControlsEnabled(false);
        statusText.setText("Saving setting…");
        io.execute(() -> {
            RootShell.Result result = RootShell.writeBoolean(key, value);
            runOnUiThread(() -> {
                if (!result.isSuccess()) {
                    suppressCallbacks = true;
                    if (masterSwitch) transparentSwitch.setChecked(transparentEnabled);
                    else powerSwitch.setChecked(powerTakeover);
                    suppressCallbacks = false;
                    statusText.setText("Could not save setting: " + result.output.trim());
                    updateControlState();
                    return;
                }

                if (masterSwitch) transparentEnabled = value;
                else powerTakeover = value;
                updateControlState();
                if (!transparentEnabled) {
                    statusText.setText("Transparent Lock is OFF. Android lockscreen behavior is normal.");
                } else if (powerTakeover) {
                    statusText.setText("ON: first short Power press locks with display ON; second press turns display OFF.");
                } else {
                    statusText.setText("ON: Power turns display OFF normally; the app-preservation hooks remain active.");
                }
            });
        });
    }

    private void updateControlState() {
        suppressCallbacks = true;
        transparentSwitch.setChecked(transparentEnabled);
        powerSwitch.setChecked(powerTakeover);
        suppressCallbacks = false;
        setControlsEnabled(rootAvailable);
        powerSwitch.setEnabled(rootAvailable && transparentEnabled);
        powerSwitch.setAlpha(transparentEnabled ? 1f : 0.45f);
    }

    private void setControlsEnabled(boolean enabled) {
        if (transparentSwitch != null) transparentSwitch.setEnabled(enabled);
        if (powerSwitch != null) powerSwitch.setEnabled(enabled && transparentEnabled);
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
