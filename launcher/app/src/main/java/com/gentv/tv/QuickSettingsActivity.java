package com.gentv.tv;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Outline;
import android.media.AudioManager;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.leanback.widget.BaseGridView;
import androidx.leanback.widget.VerticalGridView;
import androidx.recyclerview.widget.RecyclerView;

/** Translucent remote control center, opened from Home or the remote Settings key. */
public final class QuickSettingsActivity extends Activity {
    private VerticalGridView panel;
    private PanelAdapter panelAdapter;
    private View firstAction;

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(LauncherLocale.wrap(base));
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_quick_settings);
        WallpaperBackdrop.applyOverlay(this, (View) findViewById(android.R.id.content));

        FrameLayout panelFrame = findViewById(R.id.panelFrame);
        panelFrame.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(34));
            }
        });
        panelFrame.setClipToOutline(true);
        if (getResources().getBoolean(R.bool.rtl_menu_bar)) {
            FrameLayout.LayoutParams position = (FrameLayout.LayoutParams) panelFrame.getLayoutParams();
            position.gravity = Gravity.TOP | Gravity.LEFT;
            int inset = position.getMarginEnd();
            position.setMarginEnd(0);
            position.setMargins(inset, position.topMargin, 0, position.bottomMargin);
            panelFrame.setLayoutParams(position);
        }
        View scrim = findViewById(R.id.scrim);
        scrim.setOnClickListener(v -> finish());
        scrim.setFocusable(false);
        panel = findViewById(R.id.panelList);
        panel.setNumColumns(1);
        panel.setWindowAlignment(BaseGridView.WINDOW_ALIGN_BOTH_EDGE);
        panel.setWindowAlignmentOffsetPercent(50f);
        panel.setItemAlignmentOffsetPercent(50f);
        panel.setVerticalSpacing(dp(2));
        panel.setClipChildren(false);
        panel.setClipToPadding(false);
        panelAdapter = new PanelAdapter();
        panel.setAdapter(panelAdapter);
        panel.post(() -> {
            if (firstAction != null) {
                firstAction.setFocusableInTouchMode(true);
                firstAction.requestFocus();
            }
        });
    }

    private final class PanelAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        private static final int HEADER = 0;
        private static final int ROW = 1;
        private static final int MORE = 2;
        private static final int FOOTER = 3;
        private boolean expanded;

        PanelAdapter() { setHasStableIds(true); }

        @Override public int getItemCount() { return expanded ? 11 : 5; }

        @Override public long getItemId(int position) {
            if (position == 0) return 100;
            if (position == 3) return 200;
            if (position == getItemCount() - 1) return 300;
            return 400 + rowIndex(position);
        }

        @Override public int getItemViewType(int position) {
            if (position == 0) return HEADER;
            if (position == 3) return MORE;
            if (position == getItemCount() - 1) return FOOTER;
            return ROW;
        }

        @NonNull @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            int layout = type == HEADER ? R.layout.item_quick_panel_header
                    : type == MORE ? R.layout.item_quick_panel_more
                    : type == FOOTER ? R.layout.item_quick_panel_footer
                    : R.layout.item_quick_panel_row;
            View view = getLayoutInflater().inflate(layout, parent, false);
            TvFocusMotion.attachControls(view);
            if (type == HEADER) setupHeader(view);
            return new RecyclerView.ViewHolder(view) { };
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            View view = holder.itemView;
            int type = getItemViewType(position);
            if (type == ROW) {
                int index = rowIndex(position);
                ((ImageView) view.findViewById(R.id.icon)).setImageResource(rowIcon(index));
                ((TextView) view.findViewById(R.id.title)).setText(rowTitle(index));
                view.setOnClickListener(v -> {
                    if (index == 6) showDesktopModes();
                    else open(rowTarget(index));
                });
            } else if (type == MORE) {
                TextView more = (TextView) view;
                more.setText(expanded ? R.string.quick_less : R.string.quick_more);
                more.setOnClickListener(v -> {
                    expanded = !expanded;
                    more.setText(expanded ? R.string.quick_less : R.string.quick_more);
                    if (expanded) notifyItemRangeInserted(4, 6);
                    else notifyItemRangeRemoved(4, 6);
                });
            } else if (type == FOOTER) {
                ((TextView) view.findViewById(R.id.quickVersion))
                        .setText("GenTV " + BuildConfig.VERSION_NAME);
            }
        }

        private int rowIndex(int position) { return position < 3 ? position - 1 : position - 2; }
    }

    private void setupHeader(View header) {
        firstAction = header.findViewById(R.id.quickInputs);
        ((TextView) header.findViewById(R.id.quickNetworkName)).setText(networkName());
        bindAction(header, R.id.quickInputs, new Intent(this, MainActivity.class)
                .setAction(MainActivity.ACTION_VIEW_INPUTS));
        bindAction(header, R.id.quickNetwork, SystemSettings.intent(this, Settings.ACTION_WIFI_SETTINGS));
        bindAction(header, R.id.quickSystem, SystemSettings.intent(this, Settings.ACTION_SETTINGS));
        setupVolume(header);
    }

    private int rowIcon(int index) {
        switch (index) {
            case 0: return R.drawable.ic_picture;
            case 1: return R.drawable.ic_info;
            case 2: return R.drawable.ic_adb_debug;
            case 3: return R.drawable.ic_city_pin;
            case 4: return R.drawable.ic_apps;
            case 5: return R.drawable.ic_home_settings;
            case 6: return R.drawable.ic_home_settings;
            case 7: return R.drawable.ic_home_settings;
            default: return R.drawable.ic_settings;
        }
    }

    private int rowTitle(int index) {
        switch (index) {
            case 0: return R.string.quick_personalize;
            case 1: return R.string.quick_update;
            case 2: return R.string.adb_guide_title;
            case 3: return R.string.weather_settings_title;
            case 5: return R.string.home_set_default;
            case 6: return R.string.desktop_mode_title;
            case 7: return R.string.child_lock_settings;
            default: return R.string.more_apps;
        }
    }

    private Intent rowTarget(int index) {
        switch (index) {
            case 0: return new Intent(this, PersonalizationActivity.class);
            case 1: return new Intent(this, CloudSettingsActivity.class);
            case 2: return new Intent(this, AdbGuideActivity.class);
            case 3: return new Intent(this, WeatherSettingsActivity.class);
            case 5: return new Intent(this, HomeSettingsActivity.class);
            case 7: return new Intent(this, ChildSettingsActivity.class);
            default: return new Intent(this, MoreAppsActivity.class);
        }
    }

    private void bindAction(View root, int id, Intent target) {
        root.findViewById(id).setOnClickListener(v -> open(target));
    }

    private String networkName() {
        try {
            WifiManager wifi = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
            WifiInfo info = wifi == null ? null : wifi.getConnectionInfo();
            String ssid = info == null ? null : info.getSSID();
            if (ssid != null && !ssid.isEmpty() && !ssid.contains("unknown ssid")) {
                if (ssid.length() > 1 && ssid.charAt(0) == '"' && ssid.charAt(ssid.length() - 1) == '"')
                    return ssid.substring(1, ssid.length() - 1);
                return ssid;
            }
        } catch (SecurityException ignored) { }
        return getString(R.string.quick_network);
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void setupVolume(View root) {
        AudioManager audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        SeekBar volume = root.findViewById(R.id.quickVolume);
        TextView value = root.findViewById(R.id.quickVolumeValue);
        View section = root.findViewById(R.id.quickVolumeSection);
        volume.setOnFocusChangeListener((v, focused) -> section.setSelected(focused));
        if (audio == null || audio.isVolumeFixed()
                || checkSelfPermission(android.Manifest.permission.MODIFY_AUDIO_SETTINGS)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            volume.setEnabled(false);
            value.setText(R.string.quick_fixed_volume);
            return;
        }
        int stream = AudioManager.STREAM_MUSIC;
        volume.setMax(Math.max(1, audio.getStreamMaxVolume(stream)));
        volume.setProgress(audio.getStreamVolume(stream));
        value.setText(Integer.toString(volume.getProgress()));
        volume.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) { }
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (!fromUser) return;
                try {
                    audio.setStreamVolume(stream, progress, 0);
                    value.setText(Integer.toString(audio.getStreamVolume(stream)));
                } catch (SecurityException e) {
                    Toast.makeText(QuickSettingsActivity.this, R.string.not_available, Toast.LENGTH_SHORT).show();
                }
            }
        });
    }

    private void open(Intent target) {
        try {
            startActivity(target.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(this, R.string.not_available, Toast.LENGTH_SHORT).show();
        }
        finish();
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        finish();
    }

    @Override protected void onPause() {
        super.onPause();
        finish();
        overridePendingTransition(0, 0);
    }
    private void showDesktopModes() {
        DesktopMode current = DesktopMode.current(this);
        View previousFocus = getCurrentFocus();
        View choices = getLayoutInflater().inflate(R.layout.dialog_desktop_mode, null);
        View simple = choices.findViewById(R.id.desktopModeSimple);
        View pond = choices.findViewById(R.id.desktopModePond);
        choices.findViewById(R.id.simpleModeCheck).setVisibility(current == DesktopMode.SIMPLE ? View.VISIBLE : View.INVISIBLE);
        choices.findViewById(R.id.pondModeCheck).setVisibility(current == DesktopMode.POND ? View.VISIBLE : View.INVISIBLE);
        ((ImageView) choices.findViewById(R.id.modeGlassBackdrop)).setImageResource(
                current == DesktopMode.POND ? R.drawable.theme_preview_pond_blur : R.drawable.theme_preview_simple_blur);
        android.app.Dialog dialog = new android.app.Dialog(this);
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        dialog.setContentView(choices);
        simple.setOnClickListener(v -> selectDesktopMode(dialog, current, DesktopMode.SIMPLE));
        pond.setOnClickListener(v -> selectDesktopMode(dialog, current, DesktopMode.POND));
        dialog.setOnDismissListener(d -> {
            if (previousFocus != null) previousFocus.requestFocus();
        });
        dialog.show();
        android.view.Window window = dialog.getWindow();
        window.setBackgroundDrawableResource(android.R.color.transparent);
        window.setDimAmount(0.38f);
        float density = getResources().getDisplayMetrics().density;
        int available = getResources().getDisplayMetrics().widthPixels - Math.round(48 * density);
        window.setLayout(Math.min(available, Math.round(680 * density)),
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
        (current == DesktopMode.POND ? pond : simple).requestFocus();
    }

    private void selectDesktopMode(android.app.Dialog dialog, DesktopMode current, DesktopMode selected) {
        dialog.dismiss();
        if (selected == current) return;
        selected.select(this);
        startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        finish();
    }
}
