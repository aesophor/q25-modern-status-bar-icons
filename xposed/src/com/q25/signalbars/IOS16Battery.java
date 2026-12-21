package com.q25.signalbars;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;

/**
 * iOS 16 style landscape battery: pill with the level number cut out of it (or drawn on top while
 * charging / at 20% or less), green while charging, yellow in battery saver, red when low.
 *
 * Ported to Java from Iconify 7.3.0 (LandscapeBatteryiOS16.kt, battery_configs.xml),
 * https://github.com/Mahmud0808/Iconify, GPL-3.0. Unused parts (error/plus paths, color-level
 * arrays, customization options that were off) are left out.
 */
final class IOS16Battery extends Drawable {
    private static final float WIDTH = 24f, HEIGHT = 12f;
    private static final int CRITICAL_LEVEL = 20;
    private static final String PERIMETER = "M3.13,0.36L18.71,0.36A3.04 3.04 0 0 1 21.76,3.40L21.76,8.60A3.04 3.04 0 0 1 18.71,11.64L3.13,11.64A3.04 3.04 0 0 1 0.08,8.60L0.08,3.40A3.04 3.04 0 0 1 3.13,0.36zM22.61,7.72C24.35,7.19,24.35,4.81,22.61,4.28L22.61,7.72z";
    private static final String BOLT = "M17.96,5.25L19.91,5.25Q20.43,5.31,20.10,5.77L16.69,9.77C16.39,10.06,15.81,9.87,16.10,9.18L17.04,6.75L15.09,6.75Q14.57,6.69,14.90,6.23L18.31,2.23C18.61,1.94,19.19,2.13,18.90,2.82L17.96,5.25z";

    private final Path perimeterPath, boltPath;
    private final Path scaledPerimeter = new Path(), scaledBolt = new Path();
    private final Path unifiedPath = new Path(), textPath = new Path(), mergedPath = new Path();
    private final Matrix scaleMatrix = new Matrix();
    private final int intrinsicWidth, intrinsicHeight;

    private int fillColor = Color.WHITE, levelColor = Color.WHITE;
    private int level = 0;
    private boolean charging, powerSave;

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint boltPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dualToneBackgroundFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    IOS16Battery(float density, int frameColor, Typeface font) {
        intrinsicWidth = (int) (WIDTH * density);
        intrinsicHeight = (int) (HEIGHT * density);
        perimeterPath = parse(PERIMETER, true);
        boltPath = parse(BOLT, false);

        fillPaint.setColor(frameColor);
        fillPaint.setDither(true);
        fillPaint.setStyle(Paint.Style.FILL_AND_STROKE);

        boltPaint.setColor(Color.WHITE);
        boltPaint.setDither(true);
        boltPaint.setStyle(Paint.Style.FILL_AND_STROKE);

        dualToneBackgroundFill.setColor(frameColor);
        dualToneBackgroundFill.setAlpha(85);
        dualToneBackgroundFill.setDither(true);
        dualToneBackgroundFill.setStyle(Paint.Style.FILL_AND_STROKE);

        if (font != null) textPaint.setTypeface(font);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT));
    }

    /** android.util.PathParser is hidden API, but SystemUI (platform app) may use it. */
    private static Path parse(String data, boolean pillFallback) {
        try {
            return (Path) Class.forName("android.util.PathParser")
                    .getMethod("createPathFromPathData", String.class).invoke(null, data);
        } catch (Throwable t) {
            Hook.logOnce("PathParser: " + t);
            Path p = new Path();
            if (!pillFallback) return p; // no bolt rather than a solid blob
            p.addRoundRect(new RectF(0.08f, 0.36f, 21.76f, 11.64f), 3.04f, 3.04f, Path.Direction.CW);
            return p;
        }
    }

    void setState(int level, boolean charging, boolean powerSave) {
        if (level == this.level && charging == this.charging && powerSave == this.powerSave) return;
        this.level = level;
        this.charging = charging;
        this.powerSave = powerSave;
        levelColor = colorForLevel();
        invalidateSelf();
    }

    void setColors(int fg, int bg, int singleTone) {
        fillColor = fg;
        fillPaint.setColor(fg);
        dualToneBackgroundFill.setColor(bg);
        boltPaint.setColor(singleTone);
        levelColor = colorForLevel();
        invalidateSelf();
    }

    private int colorForLevel() {
        if (charging) return 0xFF34C759;
        if (powerSave) return 0xFFFFCC0A;
        if (level > CRITICAL_LEVEL) return fillColor;
        return 0xFFFF0000;
    }

    private boolean textOnTop() {
        return charging || (!powerSave && level <= CRITICAL_LEVEL);
    }

    @Override
    public void draw(Canvas c) {
        Rect b = getBounds();
        c.saveLayer(null, null);
        unifiedPath.reset();
        unifiedPath.addPath(scaledPerimeter);
        float fillFraction = level / 100f;
        fillPaint.setColor(levelColor);

        textPaint.setTextSize(b.width() * 0.42f);
        float textHeight = textPaint.getFontMetrics().ascent;
        float pctX = (b.width() + textHeight) * 0.75f;
        float pctY = b.height() * 0.8f;
        if (charging && level < 100) {
            pctX = (b.width() + textHeight) * 0.7f;
            pctX -= pctX * 0.2f;
        }
        String s = Integer.toString(level);
        textPath.reset();
        textPaint.getTextPath(s, 0, s.length(), pctX, pctY, textPath);
        mergedPath.reset();
        mergedPath.addPath(textPath);
        mergedPath.addPath(scaledBolt);

        if (!textOnTop()) { // number is a hole in the pill
            unifiedPath.op(textPath, Path.Op.DIFFERENCE);
            c.drawPath(textPath, textPaint);
        }
        c.drawPath(unifiedPath, dualToneBackgroundFill);
        c.save();
        c.clipRect(b.left, b.top, b.left + b.width() * fillFraction, b.bottom);
        c.drawPath(unifiedPath, fillPaint);
        c.restore();
        if (textOnTop()) c.drawPath(charging && level < 100 ? mergedPath : textPath, boltPaint);
        c.restore();
    }

    @Override
    protected void onBoundsChange(Rect b) {
        super.onBoundsChange(b);
        if (b.isEmpty()) scaleMatrix.setScale(1f, 1f);
        else scaleMatrix.setScale(b.right / WIDTH, b.bottom / HEIGHT);
        perimeterPath.transform(scaleMatrix, scaledPerimeter);
        boltPath.transform(scaleMatrix, scaledBolt);
    }

    @Override public void setAlpha(int alpha) { }

    @Override
    public void setColorFilter(ColorFilter cf) {
        fillPaint.setColorFilter(cf);
        dualToneBackgroundFill.setColorFilter(cf);
    }

    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    @Override public int getIntrinsicWidth() { return intrinsicWidth; }
    @Override public int getIntrinsicHeight() { return intrinsicHeight; }
}
