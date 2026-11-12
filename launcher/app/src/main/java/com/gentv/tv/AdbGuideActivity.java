package com.gentv.tv;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

/** TV-side directions for turning on debugging; the owner makes every change in system Settings. */
public final class AdbGuideActivity extends Activity {
    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(LauncherLocale.wrap(base));
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_adb_guide);
        WallpaperBackdrop.apply(this, findViewById(R.id.adbGuideScroll));
        TextView brand = findViewById(R.id.adbBrandHint);
        brand.setText(brandHint(Build.MANUFACTURER, Build.BRAND));
        findViewById(R.id.openDeveloperOptions).setOnClickListener(v ->
                open(SystemSettings.intent(this, Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)));
        findViewById(R.id.openTvSettings).setOnClickListener(v ->
                open(SystemSettings.intent(this, Settings.ACTION_SETTINGS)));
        View nativeSettings = findViewById(R.id.openNativeSettings);
        Intent vendor = SystemSettings.vendorIntent(this);
        nativeSettings.setVisibility(vendor == null ? View.GONE : View.VISIBLE);
        if (vendor != null) nativeSettings.setOnClickListener(v -> open(vendor));
        TvFocusMotion.attachControls(findViewById(android.R.id.content));
        View guide = findViewById(R.id.adbGuideScroll);
        guide.requestFocus();
        guide.post(() -> ((android.widget.ScrollView) guide).scrollTo(0, 0));
    }

    private int brandHint(String manufacturer, String brand) {
        String name = (manufacturer + " " + brand).toLowerCase(Locale.ROOT);
        if (name.contains("amazon")) return R.string.adb_guide_fire;
        if (name.contains("xiaomi") || name.contains("redmi")) return R.string.adb_guide_xiaomi;
        if (name.contains("tcl") || name.contains("ffalcon")) return R.string.adb_guide_tcl;
        if (name.contains("nvidia")) return R.string.adb_guide_nvidia;
        return R.string.adb_guide_other;
    }

    private void open(Intent intent) {
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            Toast.makeText(this, R.string.not_available, Toast.LENGTH_SHORT).show();
        }
    }
}
