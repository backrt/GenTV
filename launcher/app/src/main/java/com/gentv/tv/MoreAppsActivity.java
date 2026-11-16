package com.gentv.tv;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.text.Collator;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Installed apps in Home's tile style, with the selected Home wallpaper behind the grid. */
public final class MoreAppsActivity extends Activity {
    static final String EXTRA_HOME_PACKAGES = "com.gentv.tv.extra.HOME_PACKAGES";
    private static final float FOCUS_SCALE = 1.32f;
    private final ExecutorService loader = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<App> apps = new ArrayList<>();
    private FrameLayout root;
    private ImageView wallpaper;
    private RecyclerView grid;
    private TextView count;
    private TextView empty;
    private Catalog adapter;
    private Config config;
    private int columns;
    private PopupWindow actionPopup;
    private boolean destroyed;

    private static final class App {
        final ResolveInfo info;
        final String label;
        final Drawable banner;
        final Drawable icon;
        final int[] backdrop;
        final boolean leanback;
        boolean onHome;

        App(ResolveInfo info, String label, Drawable banner, Drawable icon, int[] backdrop,
                boolean leanback, boolean onHome) {
            this.info = info;
            this.label = label;
            this.banner = banner;
            this.icon = icon;
            this.backdrop = backdrop;
            this.leanback = leanback;
            this.onHome = onHome;
        }
    }

    @Override protected void attachBaseContext(Context base) {
        super.attachBaseContext(LauncherLocale.wrap(base));
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_more_apps);
        config = Config.load(this);
        root = findViewById(R.id.root);
        wallpaper = findViewById(R.id.wallpaper);
        WallpaperBackdrop.applyImage(this, wallpaper);
        grid = findViewById(R.id.apps);
        count = findViewById(R.id.count);
        empty = findViewById(R.id.empty);
        columns = config.columns;
        grid.setLayoutManager(new GridLayoutManager(this, columns));
        grid.setItemAnimator(null);
        grid.setClipChildren(false);
        grid.setClipToPadding(false);
        grid.setPadding(dp(10), dp(50), dp(10), dp(40));
        grid.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            // Leave enough scroll range for the last row to settle at screen centre.
            int endSpace = Math.max(dp(40), (bottom - top) / 2);
            if (grid.getPaddingBottom() != endSpace)
                grid.setPadding(grid.getPaddingLeft(), grid.getPaddingTop(), grid.getPaddingRight(), endSpace);
        });
        grid.addItemDecoration(new RecyclerView.ItemDecoration() {
            @Override public void getItemOffsets(@NonNull Rect out, @NonNull View view,
                    @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
                out.bottom = dp(14);
            }
        });
        adapter = new Catalog();
        grid.setAdapter(adapter);
        loadApps();
    }

    private void loadApps() {
        ArrayList<String> home = getIntent().getStringArrayListExtra(EXTRA_HOME_PACKAGES);
        Set<String> onHome = home == null ? null : new HashSet<>(home);
        loader.execute(() -> {
            PackageManager pm = getPackageManager();
            Map<String, ResolveInfo> unique = new LinkedHashMap<>();
            Set<String> tv = new HashSet<>();
            for (String category : new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER}) {
                for (ResolveInfo info : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(category), 0)) {
                    if (info.activityInfo == null || !info.activityInfo.exported || !info.activityInfo.enabled) continue;
                    String pkg = info.activityInfo.packageName;
                    if (pkg.equals(getPackageName())) continue;
                    if (Intent.CATEGORY_LEANBACK_LAUNCHER.equals(category)) tv.add(pkg);
                    unique.putIfAbsent(pkg, info);
                }
            }
            Set<String> added = new HashSet<>(LibraryApps.load(this));
            added.addAll(config.libraryApps);
            Set<String> removed = LibraryApps.loadRemoved(this);
            List<App> found = new ArrayList<>();
            for (ResolveInfo info : unique.values()) {
                String pkg = info.activityInfo.packageName;
                String label;
                try { label = Cards.cleanLabel(String.valueOf(info.loadLabel(pm)), pkg); }
                catch (RuntimeException error) { label = pkg; }
                ComponentName component = new ComponentName(pkg, info.activityInfo.name);
                label = DesktopStore.name(this, component.flattenToShortString(), label);
                Drawable banner = DesktopExtras.image(this, component.flattenToShortString());
                if (banner == null && !config.uniformTiles) {
                    try { banner = info.activityInfo.loadBanner(pm); }
                    catch (RuntimeException ignored) { }
                    if (banner != null && !AppAdapter.isBannerShaped(banner.getIntrinsicWidth(), banner.getIntrinsicHeight()))
                        banner = null;
                }
                Drawable icon = null;
                if (banner == null) {
                    try { icon = info.loadIcon(pm); }
                    catch (RuntimeException ignored) { }
                }
                int[] backdrop = config.uniformTiles && banner == null
                        ? AppAdapter.uniformTileColors(icon) : null;
                boolean present = onHome != null ? onHome.contains(pkg)
                        : LibraryApps.visible(tv.contains(pkg), config.hiddenApps.contains(pkg),
                                added.contains(pkg), removed.contains(pkg))
                        && !DesktopStore.hidden(this, component.flattenToShortString());
                found.add(new App(info, label, banner, icon, backdrop, tv.contains(pkg), present));
            }
            Collator collator = Collator.getInstance();
            found.sort((a, b) -> {
                int byName = collator.compare(a.label, b.label);
                return byName != 0 ? byName : a.info.activityInfo.packageName.compareTo(b.info.activityInfo.packageName);
            });
            main.post(() -> {
                if (destroyed) return;
                apps.clear();
                apps.addAll(found);
                adapter.notifyDataSetChanged();
                updateHeader();
                if (!apps.isEmpty()) grid.postDelayed(() -> {
                    RecyclerView.ViewHolder first = grid.findViewHolderForAdapterPosition(0);
                    if (first != null) first.itemView.findViewById(R.id.card).requestFocus();
                }, 50);
            });
        });
    }

    private void updateHeader() {
        count.setText(getResources().getQuantityString(R.plurals.library_app_count, apps.size(), apps.size()));
        empty.setVisibility(apps.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void open(App app) {
        Intent intent = new Intent(Intent.ACTION_MAIN).setComponent(new ComponentName(
                app.info.activityInfo.packageName, app.info.activityInfo.name));
        if (app.leanback) intent.addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try { startActivity(intent); }
        catch (ActivityNotFoundException | SecurityException error) {
            Toast.makeText(this, getString(R.string.cant_open, app.label), Toast.LENGTH_SHORT).show();
        }
    }

    private void showActions(App app, View anchor) {
        if (actionPopup != null && actionPopup.isShowing()) actionPopup.dismiss();
        TileActionBubble panel = (TileActionBubble) getLayoutInflater()
                .inflate(R.layout.popup_tile_actions, root, false);
        LinearLayout rows = panel.findViewById(R.id.rows);
        int width = dp(320);
        PopupWindow popup = new PopupWindow(panel, width, ViewGroup.LayoutParams.WRAP_CONTENT, true);
        actionPopup = popup;
        popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        popup.setOutsideTouchable(true);
        addAction(rows, popup, R.string.library_open, () -> open(app));
        addAction(rows, popup, app.onHome ? R.string.library_remove_shortcut : R.string.library_add_home, () -> {
            boolean next = !app.onHome;
            if (!LibraryApps.save(this, app.info.activityInfo.packageName, next)) {
                Toast.makeText(this, R.string.library_save_failed, Toast.LENGTH_LONG).show();
                return;
            }
            app.onHome = next;
            setResult(RESULT_OK);
            int index = apps.indexOf(app);
            if (index >= 0) adapter.notifyItemChanged(index);
        });
        Intent info = SystemSettings.appInfo(this, app.info.activityInfo.packageName);
        if (info != null) addAction(rows, popup, R.string.library_app_info, () -> startActivity(info));
        panel.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.UNSPECIFIED);
        Rect cardBounds = new Rect();
        anchor.getGlobalVisibleRect(cardBounds);
        int[] rootAt = new int[2];
        root.getLocationOnScreen(rootAt);
        cardBounds.offset(-rootAt[0], -rootAt[1]);
        float scale = FOCUS_SCALE;
        cardBounds.inset(-Math.round(anchor.getWidth() * Math.max(0f, scale - anchor.getScaleX()) / 2f),
                -Math.round(anchor.getHeight() * Math.max(0f, scale - anchor.getScaleY()) / 2f));
        int gap = dp(16), safe = dp(24), height = panel.getMeasuredHeight();
        int x, y, side;
        if (cardBounds.right + gap + width <= root.getWidth() - safe) {
            x = cardBounds.right + gap; y = cardBounds.centerY() - height / 2;
            side = TileActionBubble.RIGHT;
        } else if (cardBounds.left - width - gap >= safe) {
            x = cardBounds.left - width - gap; y = cardBounds.centerY() - height / 2;
            side = TileActionBubble.LEFT;
        } else {
            x = cardBounds.centerX() - width / 2;
            int above = cardBounds.top - height - gap;
            y = above >= safe ? above : cardBounds.bottom + gap;
            side = above >= safe ? TileActionBubble.ABOVE : TileActionBubble.BELOW;
        }
        x = Math.max(safe, Math.min(x, root.getWidth() - width - safe));
        y = Math.max(safe, Math.min(y, root.getHeight() - height - safe));
        int pointer = panel.pointerSize();
        int popupX = x - (side == TileActionBubble.RIGHT ? pointer : 0);
        int popupY = y - (side == TileActionBubble.BELOW ? pointer : 0);
        panel.pointTo(side, side <= TileActionBubble.LEFT
                ? cardBounds.centerY() - popupY : cardBounds.centerX() - popupX);
        popup.setWidth(width + (side <= TileActionBubble.LEFT ? pointer : 0));

        Path clearTile = new Path();
        clearTile.addRoundRect(new RectF(cardBounds), dp(18), dp(18), Path.Direction.CW);
        Path blurTiles = new Path();
        Rect tileBounds = new Rect();
        for (int index = 0; index < grid.getChildCount(); index++) {
            View tile = grid.getChildAt(index);
            View otherCard = tile.findViewById(R.id.card);
            if (otherCard == null || otherCard == anchor || otherCard.getVisibility() != View.VISIBLE) continue;
            if (otherCard.getGlobalVisibleRect(tileBounds)) {
                tileBounds.offset(-rootAt[0], -rootAt[1]);
                blurTiles.addRoundRect(new RectF(tileBounds), dp(20), dp(20), Path.Direction.CW);
            }
            View name = tile.findViewById(R.id.name);
            if (name != null && name.getVisibility() == View.VISIBLE && name.getGlobalVisibleRect(tileBounds)) {
                tileBounds.offset(-rootAt[0], -rootAt[1]);
                blurTiles.addRect(new RectF(tileBounds), Path.Direction.CW);
            }
        }
        int snapshotWidth = Math.max(1, Math.min(960, root.getWidth() / 2));
        int snapshotHeight = Math.max(1, Math.round(snapshotWidth
                * root.getHeight() / (float) Math.max(1, root.getWidth())));
        Bitmap snapshot = Bitmap.createBitmap(snapshotWidth, snapshotHeight, Bitmap.Config.ARGB_8888);
        final Bitmap[] blurred = {null};
        View scrim = new View(this) {
            private final Paint blurPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
            @Override protected void onDraw(Canvas canvas) {
                if (blurred[0] != null) {
                    int saved = canvas.save();
                    canvas.clipPath(blurTiles);
                    canvas.drawBitmap(blurred[0], null,
                            new Rect(0, 0, getWidth(), getHeight()), blurPaint);
                    canvas.restoreToCount(saved);
                }
                int saved = canvas.save();
                canvas.clipOutPath(clearTile);
                canvas.drawColor(0x80000000);
                canvas.restoreToCount(saved);
            }
        };
        scrim.setOnClickListener(v -> popup.dismiss());
        popup.setOnDismissListener(() -> {
            root.removeView(scrim);
            if (blurred[0] != null) blurred[0].recycle();
            if (actionPopup == popup) actionPopup = null;
            anchor.post(() -> {
                if (anchor.isAttachedToWindow() && anchor.isFocusable()) {
                    anchor.requestFocus();
                }
            });
        });
        java.util.function.Consumer<Boolean> showMenu = copied -> {
            if (destroyed || actionPopup != popup || !hasWindowFocus() || !anchor.isAttachedToWindow()) {
                snapshot.recycle();
                if (actionPopup == popup) actionPopup = null;
                return;
            }
            root.addView(scrim, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            popup.showAtLocation(root, Gravity.TOP | Gravity.LEFT, popupX, popupY);
            rows.getChildAt(0).post(() -> rows.getChildAt(0).requestFocusFromTouch());
            if (!copied) { snapshot.recycle(); return; }
            loader.execute(() -> {
                Bitmap result = WallpaperBlur.menuFrame(snapshot);
                main.post(() -> {
                    if (scrim.getParent() == root) { blurred[0] = result; scrim.invalidate(); }
                    else if (result != null) result.recycle();
                });
            });
        };
        try {
            android.view.PixelCopy.request(getWindow(), snapshot,
                    result -> showMenu.accept(result == android.view.PixelCopy.SUCCESS), main);
        } catch (IllegalArgumentException unavailable) { showMenu.accept(false); }
    }

    private void addAction(LinearLayout rows, PopupWindow popup, int title, Runnable action) {
        TextView row = (TextView) getLayoutInflater().inflate(R.layout.item_tile_action, rows, false);
        LinearLayout.LayoutParams spacing = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
        spacing.topMargin = dp(1); spacing.bottomMargin = dp(1);
        row.setLayoutParams(spacing);
        row.setText(title);
        row.setOnClickListener(v -> { popup.dismiss(); action.run(); });
        final boolean[] pressed = {false};
        row.setOnKeyListener((v, code, event) -> {
            if (code != KeyEvent.KEYCODE_DPAD_CENTER && code != KeyEvent.KEYCODE_ENTER) return false;
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (event.getRepeatCount() == 0) pressed[0] = true;
                return true;
            }
            boolean activate = pressed[0]; pressed[0] = false;
            if (activate) { popup.dismiss(); action.run(); }
            return true;
        });
        rows.addView(row);
    }

    private int dp(float value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    private void centerFocusedTile(View card) {
        if (!card.isFocused() || actionPopup != null && actionPopup.isShowing()) return;
        int[] at = new int[2];
        card.getLocationOnScreen(at);
        int[] rootAt = new int[2];
        root.getLocationOnScreen(rootAt);
        int distance = Math.round(at[1] + card.getHeight() / 2f
                - (rootAt[1] + root.getHeight() / 2f));
        if (Math.abs(distance) <= dp(2)) return;
        grid.stopScroll();
        grid.smoothScrollBy(0, distance);
    }

    @Override protected void onPause() {
        super.onPause();
        if (actionPopup != null) actionPopup.dismiss();
    }

    @Override protected void onDestroy() {
        destroyed = true;
        if (actionPopup != null) actionPopup.dismiss();
        loader.shutdownNow();
        super.onDestroy();
    }

    private final class Catalog extends RecyclerView.Adapter<AppAdapter.Holder> {
        Catalog() { setHasStableIds(true); }

        @Override public long getItemId(int position) {
            return apps.get(position).info.activityInfo.packageName.hashCode();
        }

        @NonNull @Override public AppAdapter.Holder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            View item = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_app, parent, false);
            float density = getResources().getDisplayMetrics().density;
            int inner = parent.getWidth() - parent.getPaddingLeft() - parent.getPaddingRight();
            if (inner <= 0) inner = getResources().getDisplayMetrics().widthPixels - dp(140);
            int width = AppAdapter.tileWidthPx(inner, parent.getHeight(), columns, config.rowsBelowDock,
                    config.dockTitle, config.dockRow, density);
            View card = item.findViewById(R.id.card);
            AppAdapter.configureTile(item, width, config.dockRow, config.uniformTiles, density);
            AppAdapter.Holder holder = new AppAdapter.Holder(item, null, config.animations,
                    config.animations && config.advancedEffects, config.reducedMotion,
                    config.alwaysShowNames ? 0.75f : 0f, config.focusOvershoot, FOCUS_SCALE);
            card.setForeground(getDrawable(R.drawable.my_apps_focus));
            View.OnFocusChangeListener tileFocus = card.getOnFocusChangeListener();
            card.setOnFocusChangeListener((view, focused) -> {
                tileFocus.onFocusChange(view, focused);
                if (focused) view.post(() -> centerFocusedTile(view));
            });
            return holder;
        }

        @Override public void onBindViewHolder(@NonNull AppAdapter.Holder holder, int position) {
            App app = apps.get(position);
            holder.card.setSelected(false);
            holder.name.setText(app.label);
            holder.name.setVisibility(View.VISIBLE);
            holder.name.setAlpha(holder.card.isFocused() ? 1f : config.alwaysShowNames ? 0.75f : 0f);
            if (holder.card.isFocused())
                holder.name.setTranslationY(AppAdapter.focusNameShiftPx(holder.card,
                        getResources().getDisplayMetrics().density, FOCUS_SCALE));
            holder.card.setScaleX(holder.card.isFocused()
                    ? FOCUS_SCALE : 1f);
            holder.card.setScaleY(holder.card.getScaleX());
            holder.card.setBackground(app.banner != null && app.banner.getOpacity() == PixelFormat.OPAQUE
                    ? null : holder.cardBackground);
            if (config.uniformTiles && app.banner == null)
                holder.card.setBackground(new GradientDrawable(
                        GradientDrawable.Orientation.TOP_BOTTOM, app.backdrop));
            if (app.banner != null) {
                holder.banner.setImageDrawable(app.banner);
                holder.banner.setVisibility(View.VISIBLE);
                holder.icon.setVisibility(View.GONE);
                holder.label.setVisibility(View.GONE);
            } else {
                holder.banner.setImageDrawable(null);
                holder.banner.setVisibility(View.GONE);
                holder.icon.setImageDrawable(app.icon != null ? app.icon : getDrawable(R.drawable.ic_apps));
                holder.icon.setVisibility(View.VISIBLE);
                holder.label.setText(app.label);
                holder.label.setVisibility(config.uniformTiles ? View.GONE : View.VISIBLE);
            }
            holder.card.setOnClickListener(v -> open(app));
            holder.card.setOnLongClickListener(v -> { showActions(app, v); return true; });
        }

        @Override public int getItemCount() { return apps.size(); }
    }
}
