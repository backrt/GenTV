package com.gentv.tv;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.widget.FrameLayout;

/** One glass surface for an app menu and its pointer. */
public final class TileActionBubble extends FrameLayout {
    static final int RIGHT = 0, LEFT = 1, ABOVE = 2, BELOW = 3;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;
    private int side = RIGHT;
    private float pointerCenter;

    public TileActionBubble(Context context, AttributeSet attrs) {
        super(context, attrs);
        density = getResources().getDisplayMetrics().density;
        setWillNotDraw(false);
        setClipChildren(false);
        setClipToPadding(false);
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(density);
        edge.setColor(0x8DE7EBEF);
    }

    int pointerSize() { return Math.round(16 * density); }

    void pointTo(int side, float center) {
        this.side = side;
        pointerCenter = center;
        int base = Math.round(12 * density);
        int tail = pointerSize();
        setPadding(base + (side == RIGHT ? tail : 0),
                base + (side == BELOW ? tail : 0),
                base + (side == LEFT ? tail : 0),
                base + (side == ABOVE ? tail : 0));
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth(), h = getHeight(), tail = pointerSize();
        float left = side == RIGHT ? tail : 0;
        float top = side == BELOW ? tail : 0;
        float right = w - (side == LEFT ? tail : 0);
        float bottom = h - (side == ABOVE ? tail : 0);
        float radius = 34 * density;
        float half = 11 * density;
        Path glass = new Path();
        glass.addRoundRect(new RectF(left, top, right, bottom), radius, radius, Path.Direction.CW);
        Path pointer = new Path();
        if (side == RIGHT || side == LEFT) {
            float center = Math.max(top + radius + half,
                    Math.min(pointerCenter, bottom - radius - half));
            float seam = side == RIGHT ? left + density : right - density;
            float tip = side == RIGHT ? 0 : w;
            float control = side == RIGHT ? left - 5 * density : right + 5 * density;
            pointer.moveTo(seam, center - half);
            pointer.cubicTo(control, center - half, tip, center - 3 * density, tip, center);
            pointer.cubicTo(tip, center + 3 * density, control, center + half, seam, center + half);
        } else {
            float center = Math.max(left + radius + half,
                    Math.min(pointerCenter, right - radius - half));
            float seam = side == ABOVE ? bottom - density : top + density;
            float tip = side == ABOVE ? h : 0;
            float control = side == ABOVE ? bottom + 5 * density : top - 5 * density;
            pointer.moveTo(center - half, seam);
            pointer.cubicTo(center - half, control, center - 3 * density, tip, center, tip);
            pointer.cubicTo(center + 3 * density, tip, center + half, control, center + half, seam);
        }
        pointer.close();
        glass.op(pointer, Path.Op.UNION);
        fill.setShader(new LinearGradient(0, top, 0, bottom,
                new int[]{0xE0575556, 0xEA393838, 0xEE292C31},
                null, Shader.TileMode.CLAMP));
        canvas.drawPath(glass, fill);
        canvas.drawPath(glass, edge);
    }
}
