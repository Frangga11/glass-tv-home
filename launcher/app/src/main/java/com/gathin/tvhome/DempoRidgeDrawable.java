package com.gathin.tvhome;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/**
 * The line under the settings header: a hairline that rises once into the twin summit of Mount Dempo,
 * under the name it shares, and fades out towards both ends. It is drawn, not animated.
 */
final class DempoRidgeDrawable extends Drawable {
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path ridge = new Path();
    private final float density;
    private final float peakCentrePx;

    /** @param peakCentrePx where the summit stands, from the left edge */
    DempoRidgeDrawable(float density, float peakCentrePx) {
        this.density = density;
        this.peakCentrePx = peakCentrePx;
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(Math.max(1f, 1.4f * density));
        stroke.setStrokeJoin(Paint.Join.ROUND);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        glow.setStyle(Paint.Style.FILL);
    }

    @Override
    protected void onBoundsChange(Rect bounds) {
        float w = bounds.width();
        float h = bounds.height();
        if (w <= 0 || h <= 0) return;
        float base = bounds.top + h - 3f * density;
        float top = bounds.top + 1.5f * density;
        float half = 64f * density; // half the mountain's width
        float x0 = bounds.left;
        float c = bounds.left + Math.max(half, Math.min(w - half, peakCentrePx));
        float rise = base - top;
        ridge.reset();
        ridge.moveTo(x0, base);
        ridge.lineTo(c - half, base);
        // Long western slope, the main summit, a small saddle, the second crater, a short eastern slope.
        ridge.cubicTo(c - half * 0.55f, base, c - half * 0.30f, top + rise * 0.10f, c - half * 0.12f, top);
        ridge.cubicTo(c - half * 0.04f, top - rise * 0.02f, c + half * 0.04f, top + rise * 0.32f, c + half * 0.14f, top + rise * 0.30f);
        ridge.cubicTo(c + half * 0.22f, top + rise * 0.28f, c + half * 0.26f, top + rise * 0.16f, c + half * 0.32f, top + rise * 0.20f);
        ridge.cubicTo(c + half * 0.55f, top + rise * 0.45f, c + half * 0.72f, base, c + half, base);
        ridge.lineTo(bounds.right, base);

        float right = bounds.right;
        stroke.setShader(new LinearGradient(x0, 0, right, 0,
                new int[]{0x00FFFFFF, 0x8CFFFFFF, 0xD9FFFFFF, 0x59FFFFFF, 0x00FFFFFF},
                new float[]{0f, Math.max(0.01f, (c - half - x0) / w), (c - x0) / w,
                        Math.min(0.99f, (c + half * 3f - x0) / w), 1f},
                Shader.TileMode.CLAMP));
        // A faint light under the summit only, so the mountain reads as a shape and not just a line.
        glow.setShader(new LinearGradient(0, top, 0, base, 0x1FFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
    }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        if (b.isEmpty()) return;
        canvas.save();
        canvas.clipRect(b);
        Path fill = new Path(ridge);
        fill.lineTo(b.right, b.bottom);
        fill.lineTo(b.left, b.bottom);
        fill.close();
        canvas.drawPath(fill, glow);
        canvas.drawPath(ridge, stroke);
        canvas.restore();
    }

    @Override public void setAlpha(int alpha) {
        stroke.setAlpha(alpha);
        glow.setAlpha(alpha);
    }

    @Override public void setColorFilter(ColorFilter filter) {
        stroke.setColorFilter(filter);
        glow.setColorFilter(filter);
    }

    @Override public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
