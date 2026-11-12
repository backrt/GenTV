package com.gentv.tv;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Outline;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.animation.DecelerateInterpolator;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.leanback.widget.BaseGridView;
import androidx.leanback.widget.HorizontalGridView;
import androidx.recyclerview.widget.RecyclerView;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Large preview and two Leanback thumbnail rows; image decoding never blocks focus scrolling. */
public final class PersonalizationActivity extends Activity {
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService decoder = Executors.newSingleThreadExecutor();
    private final Set<Integer> loading = new HashSet<>();
    private final Bitmap[][] thumbnails = {
            new Bitmap[BundledWallpapers.IDS.length],
            new Bitmap[BundledWallpapers.MOTION_IDS.length]
    };
    private LruCache<Integer, Bitmap> previews;
    private ImageView preview;
    private ImageView previousPreview;
    private HorizontalGridView stillChoices;
    private HorizontalGridView motionChoices;
    private BundledVideoPreview videoPreview;
    private Bitmap shownBitmap;
    private String selected;
    private int requestedResource;
    private int selectedMotionResource;
    private int previewSample;
    private boolean ready;
    private boolean closed;

    @Override protected void attachBaseContext(Context base) {
        super.attachBaseContext(LauncherLocale.wrap(base));
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_personalization);
        WallpaperBackdrop.apply(this, ((android.view.ViewGroup) findViewById(android.R.id.content)).getChildAt(0));
        selected = BundledWallpapers.selected(this);
        ActivityManager memory = getSystemService(ActivityManager.class);
        boolean lowRam = memory != null && memory.isLowRamDevice();
        previewSample = lowRam ? 2 : 1;
        previews = new LruCache<Integer, Bitmap>(lowRam ? 8 * 1024 * 1024 : 28 * 1024 * 1024) {
            @Override protected int sizeOf(Integer key, Bitmap value) { return value.getByteCount(); }
        };
        preview = findViewById(R.id.wallpaperPreview);
        previousPreview = findViewById(R.id.wallpaperPreviousPreview);
        stillChoices = findViewById(R.id.wallpaperChoices);
        motionChoices = findViewById(R.id.wallpaperMotionChoices);
        videoPreview = new BundledVideoPreview(this, findViewById(R.id.wallpaperVideoPreview));
        configure(stillChoices);
        configure(motionChoices);

        int group = 0, index = 0;
        for (int i = 0; i < BundledWallpapers.IDS.length; i++)
            if (BundledWallpapers.IDS[i].equals(selected)) index = i;
        for (int i = 0; i < BundledWallpapers.MOTION_IDS.length; i++)
            if (BundledWallpapers.MOTION_IDS[i].equals(selected)) { group = 1; index = i; }
        final int initialGroup = group, initialIndex = index;
        requestedResource = imageAt(group, index);
        selectedMotionResource = videoAt(group, index);
        decoder.execute(() -> {
            Bitmap first = decode(requestedResource, previewSample);
            Bitmap[][] loaded = {
                    new Bitmap[BundledWallpapers.IDS.length],
                    new Bitmap[BundledWallpapers.MOTION_IDS.length]
            };
            for (int column = 0; column < loaded.length; column++)
                for (int choice = 0; choice < loaded[column].length; choice++)
                    loaded[column][choice] = decode(imageAt(column, choice), 4);
            main.post(() -> {
                if (closed) return;
                for (int column = 0; column < loaded.length; column++)
                    System.arraycopy(loaded[column], 0, thumbnails[column], 0, loaded[column].length);
                if (first != null) { previews.put(requestedResource, first); showBitmap(first); }
                stillChoices.setAdapter(new ChoiceAdapter(0));
                motionChoices.setAdapter(new ChoiceAdapter(1));
                ready = true;
                HorizontalGridView target = initialGroup == 0 ? stillChoices : motionChoices;
                target.setSelectedPosition(initialIndex);
                target.postDelayed(() -> {
                    RecyclerView.ViewHolder holder = target.findViewHolderForAdapterPosition(initialIndex);
                    if (holder != null) holder.itemView.requestFocusFromTouch();
                }, 60);
                prefetch(initialGroup);
            });
        });
    }

    private void configure(HorizontalGridView row) {
        row.setNumRows(1);
        row.setHorizontalSpacing(dp(10));
        row.setWindowAlignment(BaseGridView.WINDOW_ALIGN_BOTH_EDGE);
        row.setWindowAlignmentOffsetPercent(50f);
        row.setItemAlignmentOffsetPercent(50f);
        row.setClipChildren(false);
        row.setClipToPadding(false);
    }

    private int imageAt(int group, int index) {
        return group == 0 ? BundledWallpapers.IMAGES[index] : BundledWallpapers.MOTION_IMAGES[index];
    }

    private int videoAt(int group, int index) {
        return group == 0 ? 0 : BundledWallpapers.MOTION_VIDEOS[index];
    }

    private void requestPreview(int group, int index) {
        int resource = imageAt(group, index);
        requestedResource = resource;
        selectedMotionResource = videoAt(group, index);
        videoPreview.select(selectedMotionResource);
        Bitmap cached = previews.get(resource);
        if (cached != null) showBitmap(cached);
        else queuePreview(resource);
    }

    private void queuePreview(int resource) {
        if (previews.get(resource) != null || !loading.add(resource)) return;
        decoder.execute(() -> {
            Bitmap bitmap = decode(resource, previewSample);
            main.post(() -> {
                loading.remove(resource);
                if (closed || bitmap == null) return;
                previews.put(resource, bitmap);
                if (requestedResource == resource) showBitmap(bitmap);
            });
        });
    }

    private void prefetch(int firstGroup) {
        for (int pass = 0; pass < 2; pass++) {
            int group = pass == 0 ? firstGroup : 1 - firstGroup;
            int count = group == 0 ? BundledWallpapers.IDS.length : BundledWallpapers.MOTION_IDS.length;
            for (int i = 0; i < count; i++) queuePreview(imageAt(group, i));
        }
    }

    private void showBitmap(Bitmap bitmap) {
        if (shownBitmap == bitmap) return;
        preview.animate().cancel();
        boolean previous = preview.getDrawable() != null;
        if (previous) {
            previousPreview.setImageDrawable(preview.getDrawable());
            previousPreview.setVisibility(View.VISIBLE);
        }
        preview.setImageBitmap(bitmap);
        shownBitmap = bitmap;
        preview.setAlpha(previous ? 0f : 1f);
        if (previous) preview.animate().alpha(1f).setDuration(230)
                .withEndAction(() -> {
                    previousPreview.setImageDrawable(null);
                    previousPreview.setVisibility(View.GONE);
                }).start();
    }

    private Bitmap decode(int resource, int sample) {
        try {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sample;
            options.inPreferredConfig = Bitmap.Config.RGB_565;
            return BitmapFactory.decodeResource(getResources(), resource, options);
        } catch (RuntimeException | OutOfMemoryError error) {
            return null;
        }
    }

    private int dp(float value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    @Override protected void onPause() {
        videoPreview.stop();
        super.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        if (ready && selectedMotionResource != 0) videoPreview.select(selectedMotionResource);
    }

    @Override protected void onDestroy() {
        closed = true;
        decoder.shutdownNow();
        videoPreview.close();
        previousPreview.setImageDrawable(null);
        super.onDestroy();
    }

    private final class ChoiceAdapter extends RecyclerView.Adapter<ChoiceHolder> {
        private final int group;

        ChoiceAdapter(int group) { this.group = group; setHasStableIds(true); }

        @NonNull @Override public ChoiceHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            View item = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_wallpaper_choice, parent, false);
            View card = item.findViewById(R.id.wallpaperCard);
            card.setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View view, Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(20));
                }
            });
            card.setClipToOutline(true);
            item.setOnFocusChangeListener((view, focused) -> {
                card.setSelected(focused);
                view.animate().cancel();
                view.animate().scaleX(focused ? 1.045f : 1f).scaleY(focused ? 1.045f : 1f)
                        .setDuration(focused ? 170 : 135)
                        .setInterpolator(new DecelerateInterpolator()).start();
                if (focused) {
                    HorizontalGridView row = group == 0 ? stillChoices : motionChoices;
                    int position = row.getChildAdapterPosition(view);
                    if (position != RecyclerView.NO_POSITION) requestPreview(group, position);
                }
            });
            return new ChoiceHolder(item);
        }

        @Override public void onBindViewHolder(@NonNull ChoiceHolder holder, int position) {
            holder.image.setImageBitmap(thumbnails[group][position]);
            holder.name.setText(group == 0 ? BundledWallpapers.TITLES[position]
                    : BundledWallpapers.MOTION_TITLES[position]);
            String id = group == 0 ? BundledWallpapers.IDS[position]
                    : BundledWallpapers.MOTION_IDS[position];
            holder.selectedBadge.setVisibility(id.equals(selected) ? View.VISIBLE : View.GONE);
            holder.itemView.setOnClickListener(view -> {
                BundledWallpapers.select(PersonalizationActivity.this, id);
                finish();
            });
        }

        @Override public long getItemId(int position) { return position; }
        @Override public int getItemCount() {
            return group == 0 ? BundledWallpapers.IDS.length : BundledWallpapers.MOTION_IDS.length;
        }
    }

    private static final class ChoiceHolder extends RecyclerView.ViewHolder {
        final ImageView image;
        final TextView name;
        final TextView selectedBadge;

        ChoiceHolder(View item) {
            super(item);
            image = item.findViewById(R.id.wallpaperImage);
            name = item.findViewById(R.id.wallpaperName);
            selectedBadge = item.findViewById(R.id.selectedBadge);
        }
    }
}
