package com.gridguard;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;

import java.io.ByteArrayOutputStream;

public final class ImageOperations {
    private ImageOperations() {}

    /** A generated, copyright-free test scene for an offline committee demonstration. */
    public static Bitmap createDemoImage() {
        int width = 960;
        int height = 640;
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setShader(new LinearGradient(0, 0, 0, height,
                new int[]{0xff152a44, 0xff447ca0, 0xffd6b984}, null, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, width, height, paint);
        paint.setShader(null);

        paint.setColor(0xff26364a);
        Path ridge = new Path();
        ridge.moveTo(0, 390); ridge.lineTo(150, 300); ridge.lineTo(290, 375);
        ridge.lineTo(480, 260); ridge.lineTo(690, 375); ridge.lineTo(820, 290);
        ridge.lineTo(960, 365); ridge.lineTo(960, 640); ridge.lineTo(0, 640); ridge.close();
        canvas.drawPath(ridge, paint);
        paint.setColor(0xff172638);
        canvas.drawRect(0, 470, width, height, paint);

        // A desk and an original document illustration give the test image edges and texture.
        paint.setColor(0xff6d4535);
        canvas.drawRoundRect(110, 445, 850, 590, 28, 28, paint);
        paint.setColor(0xff9b694b);
        canvas.drawRect(135, 470, 825, 495, paint);
        paint.setColor(0xffeadfc8);
        canvas.drawRoundRect(295, 180, 660, 490, 14, 14, paint);
        paint.setColor(0xff26384a);
        paint.setTextSize(30);
        canvas.drawText("GRIDGUARD / FIELD NOTE", 325, 230, paint);
        paint.setColor(0xff49766f);
        canvas.drawRoundRect(325, 255, 625, 267, 6, 6, paint);
        paint.setColor(0xff8796a2);
        for (int i = 0; i < 7; i++) {
            float y = 295 + i * 25;
            canvas.drawRoundRect(325, y, i == 4 ? 505 : 625, y + 7, 4, 4, paint);
        }
        paint.setColor(0xffcb785e);
        canvas.drawCircle(580, 413, 27, paint);
        paint.setColor(0xfff4d48b);
        canvas.drawCircle(580, 413, 13, paint);

        paint.setColor(0x664ad8c8);
        canvas.drawRoundRect(46, 46, 325, 104, 18, 18, paint);
        paint.setColor(0xffe9fbf8);
        paint.setTextSize(25);
        canvas.drawText("GRIDGUARD  •  DEMO", 68, 83, paint);
        return bitmap;
    }

    public static Bitmap simulateCrop(Bitmap source) {
        int cropX = align4(source.getWidth() / 10);
        int cropY = align4(source.getHeight() / 10);
        if (source.getWidth() < 40 || source.getHeight() < 40) {
            return source.copy(Bitmap.Config.ARGB_8888, true);
        }
        int width = Math.max(32, source.getWidth() - cropX * 2);
        int height = Math.max(32, source.getHeight() - cropY * 2);
        width = Math.min(width, source.getWidth() - cropX);
        height = Math.min(height, source.getHeight() - cropY);
        return Bitmap.createBitmap(source, cropX, cropY, width, height);
    }

    public static Bitmap simulateJpegCompression(Bitmap source, int quality) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        source.compress(Bitmap.CompressFormat.JPEG, quality, bytes);
        byte[] encoded = bytes.toByteArray();
        Bitmap result = android.graphics.BitmapFactory.decodeByteArray(encoded, 0, encoded.length);
        return result == null ? source.copy(Bitmap.Config.ARGB_8888, true) : result.copy(Bitmap.Config.ARGB_8888, true);
    }

    public static Bitmap simulateLocalTamper(Bitmap source) {
        Bitmap result = source.copy(Bitmap.Config.ARGB_8888, true);
        Canvas canvas = new Canvas(result);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        float left = source.getWidth() * 0.62f;
        float top = source.getHeight() * 0.56f;
        float right = Math.min(source.getWidth() - 8, left + source.getWidth() * 0.2f);
        float bottom = Math.min(source.getHeight() - 8, top + source.getHeight() * 0.17f);
        paint.setColor(0xffe34f46);
        canvas.drawRoundRect(left, top, right, bottom, 12, 12, paint);
        paint.setColor(0xffffd184);
        paint.setStrokeWidth(Math.max(3, source.getWidth() / 180f));
        canvas.drawLine(left + 15, top + 18, right - 15, bottom - 18, paint);
        canvas.drawLine(right - 15, top + 18, left + 15, bottom - 18, paint);
        return result;
    }

    private static int align4(int value) { return Math.max(4, (value / 4) * 4); }
}
