package com.tabdesk;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
/** The wallpaper, cropped from its centre in both orientations. It is soft already, so clear panels on it look like frosted glass. */
final class Wall extends Drawable {
    private static Bitmap pic; private final Paint p = new Paint(Paint.FILTER_BITMAP_FLAG); private final Rect from = new Rect();
    Wall(Context c) { synchronized (Wall.class) { if (pic == null) pic = BitmapFactory.decodeResource(c.getResources(), R.drawable.bg); } }
    protected void onBoundsChange(Rect b) { int w = pic.getWidth(), h = pic.getHeight(); if (b.isEmpty()) return; float k = Math.max(b.width() / (float) w, b.height() / (float) h); int x = Math.round(b.width() / k), y = Math.round(b.height() / k); from.set((w - x) / 2, (h - y) / 2, (w + x) / 2, (h + y) / 2); }
    public void draw(Canvas c) { c.drawBitmap(pic, from, getBounds(), p); }
    public void setAlpha(int a) { p.setAlpha(a); }
    public void setColorFilter(ColorFilter f) { p.setColorFilter(f); }
    public int getOpacity() { return PixelFormat.OPAQUE; }
}
