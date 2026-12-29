package com.radioteka.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;

import java.io.InputStream;
import java.util.HashMap;

public class LogoLoader {
    private static final HashMap<String, Bitmap> cache = new HashMap<String, Bitmap>();

    public static Bitmap get(Context ctx, Station s, Typeface bold) {
        Bitmap b = cache.get(s.id);
        if (b != null) return b;
        b = load(ctx, s, bold);
        cache.put(s.id, b);
        return b;
    }

    private static Bitmap load(Context ctx, Station s, Typeface bold) {
        if (s.logo != null) {
            try {
                InputStream in = ctx.getAssets().open("logos/" + s.logo);
                Bitmap raw = BitmapFactory.decodeStream(in);
                in.close();
                if (raw != null) return raw;
            } catch (Exception ignored) {}
        }
        return avatar(s, bold);
    }

    private static Bitmap avatar(Station s, Typeface bold) {
        int size = 96;
        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        int color = Stations.categoryColor(s.category);
        p.setColor(color);
        c.drawCircle(size / 2f, size / 2f, size / 2f, p);
        p.setColor(0xFFFFFFFF);
        p.setTextSize(size * 0.48f);
        p.setTypeface(bold != null ? bold : Typeface.DEFAULT_BOLD);
        p.setTextAlign(Paint.Align.CENTER);
        String letter = s.name.length() > 0 ? s.name.substring(0, 1) : "؟";
        Paint.FontMetrics fm = p.getFontMetrics();
        float y = size / 2f - (fm.ascent + fm.descent) / 2f;
        c.drawText(letter, size / 2f, y, p);
        return bmp;
    }
}
