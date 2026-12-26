package com.q25.signalbars;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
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
 * Android 17 style battery: a rounded pill filled up to the level, with the number on top. Green with
 * a bolt over its right edge while charging, yellow in battery saver, red when low; otherwise the
 * icon color, with a small tip on the right.
 *
 * State and color handling started as a port of Iconify 7.3.0 (LandscapeBatteryiOS16.kt),
 * https://github.com/Mahmud0808/Iconify, GPL-3.0. The shapes are this project's own.
 */
final class PillBattery extends Drawable {
    /** Drawing units: the pill is 69 x 38; the bolt or tip sticks out on the right. */
    static final float WIDTH_CHARGING = 88f, WIDTH_IDLE = 76f, HEIGHT = 38f;
    private static final float BODY = 69f, RADIUS = 11f, DIGITS_HEIGHT = 26f, DIGITS_MAX_WIDTH = 58f;
    private static final float BOLT_STROKE = 1.8f, BOLT_GAP = 2.2f;
    private static final int CRITICAL_LEVEL = 20;
    private static final int GREEN = 0xFF0DCD3F, YELLOW = 0xFFFFCC0A, RED = 0xFFFF3B30;

    private float unit; // intrinsic px per drawing unit
    private final Path body = new Path(), tip = new Path(), bolt = new Path(), digits = new Path();
    private final Rect textBounds = new Rect();

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint boltPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint boltGap = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);

    private int iconColor = Color.WHITE;
    private int level;
    private boolean charging, powerSave;

    /** @param chargingWidthPx icon width while charging (the widest state) */
    PillBattery(float chargingWidthPx, int iconColor, Typeface font) {
        unit = chargingWidthPx / WIDTH_CHARGING;
        this.iconColor = iconColor | 0xFF000000;

        body.addRoundRect(new RectF(0, 0, BODY, HEIGHT), RADIUS, RADIUS, Path.Direction.CW);
        tip.addRoundRect(new RectF(71.5f, 12, WIDTH_IDLE, 26),
                new float[] {0, 0, 4, 4, 4, 4, 0, 0}, Path.Direction.CW);
        bolt.moveTo(78.6f, 6.6f);
        bolt.lineTo(77.5f, 16.2f);
        bolt.lineTo(87.5f, 16.2f);
        bolt.lineTo(74.7f, 31.4f);
        bolt.lineTo(75.8f, 21.8f);
        bolt.lineTo(65.6f, 21.8f);
        bolt.close();

        // Corners are rounded by the stroke. (CornerPathEffect cuts the sharp tips off instead.)
        boltPaint.setStyle(Paint.Style.FILL_AND_STROKE);
        boltPaint.setStrokeWidth(BOLT_STROKE);
        boltPaint.setStrokeJoin(Paint.Join.ROUND);
        boltGap.setStyle(Paint.Style.FILL_AND_STROKE);
        boltGap.setStrokeWidth(BOLT_STROKE + 2 * BOLT_GAP);
        boltGap.setStrokeJoin(Paint.Join.ROUND);
        boltGap.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));

        if (font != null) text.setTypeface(font);
        text.setTextSize(100f); // the outline is scaled to DIGITS_HEIGHT
    }

    float widthUnits() {
        return charging ? WIDTH_CHARGING : WIDTH_IDLE;
    }

    void setState(int level, boolean charging, boolean powerSave) {
        level = Math.max(0, Math.min(100, level));
        if (level == this.level && charging == this.charging && powerSave == this.powerSave) return;
        this.level = level;
        this.charging = charging;
        this.powerSave = powerSave;
        invalidateSelf(); // ImageView also picks up a changed intrinsic width here
    }

    /** @param px see the constructor */
    void setChargingWidth(float px) {
        if (px / WIDTH_CHARGING == unit) return;
        unit = px / WIDTH_CHARGING;
        invalidateSelf();
    }

    void setColor(int singleTone) {
        int c = singleTone | 0xFF000000; // always opaque, or the digits get hard to read on light backgrounds
        if (c == iconColor) return;
        iconColor = c;
        invalidateSelf();
    }

    private int levelColor() {
        if (charging) return GREEN;
        if (powerSave) return YELLOW;
        return level <= CRITICAL_LEVEL ? RED : iconColor;
    }

    @Override
    public void draw(Canvas c) {
        Rect b = getBounds();
        if (b.isEmpty()) return;
        c.saveLayer(b.left, b.top, b.right, b.bottom, null);
        c.translate(b.left, b.top);
        c.scale(b.width() / widthUnits(), b.height() / HEIGHT);

        // Empty part: icon color at 55%, so the digits stay readable on it
        fill.setColor((iconColor & 0x00FFFFFF) | 0x8C000000);
        c.drawPath(body, fill);
        float edge = BODY * level / 100f;
        c.save();
        c.clipRect(0, 0, edge, HEIGHT);
        fill.setColor(levelColor());
        c.drawPath(body, fill);
        c.restore();

        // Green, yellow and red need black digits, also on a light background, where the empty part needs white ones
        int onEmpty = Color.luminance(iconColor) > 0.5f ? Color.BLACK : Color.WHITE;
        int onFill = levelColor() == iconColor ? onEmpty : Color.BLACK;
        if (onFill == onEmpty) {
            drawDigits(c, onEmpty);
        } else {
            c.save();
            c.clipRect(0, 0, edge, HEIGHT);
            drawDigits(c, onFill);
            c.restore();
            c.save();
            c.clipOutRect(0, 0, edge, HEIGHT);
            drawDigits(c, onEmpty);
            c.restore();
        }

        if (charging) {
            c.drawPath(bolt, boltGap);
            boltPaint.setColor(iconColor);
            c.drawPath(bolt, boltPaint);
        } else {
            fill.setColor(level == 100 || powerSave || level <= CRITICAL_LEVEL ? levelColor()
                    : (iconColor & 0x00FFFFFF) | 0x8C000000);
            c.drawPath(tip, fill);
        }
        c.restore();
    }

    private void drawDigits(Canvas c, int color) {
        text.setColor(color);
        c.save();
        layoutDigits(c);
        c.drawPath(digits, text);
        c.restore();
    }

    /** Set {@link #digits} and transform the canvas so they sit centered in the pill, whatever the font. */
    private void layoutDigits(Canvas c) {
        String s = Integer.toString(level);
        text.getTextBounds("0", 0, 1, textBounds);
        float sy = DIGITS_HEIGHT / Math.max(1, textBounds.height()), bottom = textBounds.bottom;
        text.getTextBounds(s, 0, s.length(), textBounds);
        float sx = Math.min(sy, DIGITS_MAX_WIDTH / Math.max(1, textBounds.width()));
        text.getTextPath(s, 0, s.length(), 0, 0, digits);
        c.translate(BODY / 2 - textBounds.exactCenterX() * sx, (HEIGHT + DIGITS_HEIGHT) / 2 - bottom * sy);
        c.scale(sx, sy);
    }

    @Override public void setAlpha(int alpha) { }
    @Override public void setColorFilter(ColorFilter cf) { }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    @Override public int getIntrinsicWidth() { return Math.round(widthUnits() * unit); }
    @Override public int getIntrinsicHeight() { return Math.round(HEIGHT * unit); }
}
