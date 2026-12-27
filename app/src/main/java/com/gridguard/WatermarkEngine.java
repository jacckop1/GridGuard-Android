package com.gridguard;

import android.graphics.Bitmap;

import java.nio.charset.StandardCharsets;

/** A small, fully local repeated luminance watermark for the graduation prototype. */
public final class WatermarkEngine {
    private static final int VERSION = 1;
    private static final int MAX_ID_BYTES = 16;
    private static final int PACKET_BYTES = 20;
    private static final int BIT_COUNT = PACKET_BYTES * 8;
    private static final int BIT_COLUMNS = 10;
    private static final int BIT_ROWS = 16;
    private static final int CELL_DELTA = 26;

    private WatermarkEngine() {}

    public static final class EmbedResult {
        public final Bitmap bitmap;
        public final int cellSize;
        public final double psnr;
        public final int repetitions;

        EmbedResult(Bitmap bitmap, int cellSize, double psnr, int repetitions) {
            this.bitmap = bitmap;
            this.cellSize = cellSize;
            this.psnr = psnr;
            this.repetitions = repetitions;
        }
    }

    public static final class ExtractionResult {
        public final boolean confirmed;
        public final String recipientId;
        public final int cellSize;
        public final int confidence;
        public final String message;

        ExtractionResult(boolean confirmed, String recipientId, int cellSize, int confidence, String message) {
            this.confirmed = confirmed;
            this.recipientId = recipientId;
            this.cellSize = cellSize;
            this.confidence = confidence;
            this.message = message;
        }
    }

    public static EmbedResult embed(Bitmap source, String recipientId) {
        if (source == null) throw new IllegalArgumentException("اختَر صورة أولاً");
        byte[] id = recipientId.trim().getBytes(StandardCharsets.UTF_8);
        if (id.length == 0 || id.length > MAX_ID_BYTES) {
            throw new IllegalArgumentException("المعرّف لازم يكون من 1 إلى 16 بايت UTF-8");
        }

        int width = source.getWidth();
        int height = source.getHeight();
        int cell = Math.max(2, Math.min(8, Math.min(width / (BIT_COLUMNS * 2), height / BIT_ROWS)));
        int tileWidth = BIT_COLUMNS * 2 * cell;
        int tileHeight = BIT_ROWS * cell;
        if (width < tileWidth || height < tileHeight) {
            throw new IllegalArgumentException("الصورة صغيرة جداً لإضافة العلامة المائية");
        }

        byte[] packet = createPacket(id);
        Bitmap output = source.copy(Bitmap.Config.ARGB_8888, true);
        int[] pixels = new int[width * height];
        output.getPixels(pixels, 0, width, 0, 0, width, height);
        int repetitions = 0;

        for (int tileY = 0; tileY + tileHeight <= height; tileY += tileHeight) {
            for (int tileX = 0; tileX + tileWidth <= width; tileX += tileWidth) {
                for (int bit = 0; bit < BIT_COUNT; bit++) {
                    int col = bit % BIT_COLUMNS;
                    int row = bit / BIT_COLUMNS;
                    int x = tileX + col * 2 * cell;
                    int y = tileY + row * cell;
                    boolean one = ((packet[bit >>> 3] >>> (7 - (bit & 7))) & 1) != 0;
                    forcePairDifference(pixels, width, x, y, cell, one ? CELL_DELTA : -CELL_DELTA);
                }
                repetitions++;
            }
        }
        output.setPixels(pixels, 0, width, 0, 0, width, height);
        return new EmbedResult(output, cell, calculatePsnr(source, output), repetitions);
    }

    /** cellHint=0 searches supported cell sizes; a sidecar can supply the exact size. */
    public static ExtractionResult extract(Bitmap bitmap, int cellHint) {
        if (bitmap == null) return new ExtractionResult(false, "", 0, 0, "ماكو صورة للفحص");
        IntegralLuma luma = new IntegralLuma(bitmap);
        int first = cellHint > 0 ? cellHint : 8;
        int last = cellHint > 0 ? cellHint : 2;
        for (int cell = first; cell >= last; cell--) {
            ExtractionResult result = extractWithCell(luma, cell);
            if (result.confirmed) return result;
        }
        return new ExtractionResult(false, "", cellHint, 0,
                "تعذّر تأكيد المعرّف؛ قد تكون الصورة مقصوصة أو متضررة كثيراً");
    }

    private static ExtractionResult extractWithCell(IntegralLuma luma, int cell) {
        int tileWidth = BIT_COLUMNS * 2 * cell;
        int tileHeight = BIT_ROWS * cell;
        if (luma.width < tileWidth || luma.height < tileHeight) {
            return new ExtractionResult(false, "", cell, 0, "");
        }
        int maxX = Math.min(tileWidth, luma.width - tileWidth + 1);
        int maxY = Math.min(tileHeight, luma.height - tileHeight + 1);
        byte[] packet = new byte[PACKET_BYTES];

        // Searching the tile phase lets a complete repeated tile still be found after an arbitrary crop.
        for (int sy = 0; sy < maxY; sy++) {
            for (int sx = 0; sx < maxX; sx++) {
                java.util.Arrays.fill(packet, (byte) 0);
                int weakBits = 0;
                for (int bit = 0; bit < BIT_COUNT; bit++) {
                    int col = bit % BIT_COLUMNS;
                    int row = bit / BIT_COLUMNS;
                    int x = sx + col * 2 * cell;
                    int y = sy + row * cell;
                    int a = luma.average(x, y, cell);
                    int b = luma.average(x + cell, y, cell);
                    if (Math.abs(a - b) < 6) weakBits++;
                    if (a >= b) packet[bit >>> 3] |= (byte) (1 << (7 - (bit & 7)));
                }
                if (weakBits > BIT_COUNT / 5 || !validPacket(packet)) continue;
                int length = packet[1] & 0xff;
                String id = new String(packet, 2, length, StandardCharsets.UTF_8);
                return new ExtractionResult(true, id, cell,
                        Math.max(0, 100 - (weakBits * 100 / BIT_COUNT)), "تم استخراج المعرّف والتحقق من CRC");
            }
        }
        return new ExtractionResult(false, "", cell, 0, "");
    }

    private static byte[] createPacket(byte[] id) {
        byte[] packet = new byte[PACKET_BYTES];
        packet[0] = VERSION;
        packet[1] = (byte) id.length;
        System.arraycopy(id, 0, packet, 2, id.length);
        int crc = crc16(packet, 0, 18);
        packet[18] = (byte) (crc >>> 8);
        packet[19] = (byte) crc;
        return packet;
    }

    private static boolean validPacket(byte[] packet) {
        if ((packet[0] & 0xff) != VERSION) return false;
        int length = packet[1] & 0xff;
        if (length < 1 || length > MAX_ID_BYTES) return false;
        int expected = ((packet[18] & 0xff) << 8) | (packet[19] & 0xff);
        return expected == crc16(packet, 0, 18);
    }

    private static int crc16(byte[] bytes, int start, int endExclusive) {
        int crc = 0xffff;
        for (int i = start; i < endExclusive; i++) {
            crc ^= (bytes[i] & 0xff) << 8;
            for (int bit = 0; bit < 8; bit++) {
                crc = (crc & 0x8000) != 0 ? ((crc << 1) ^ 0x1021) & 0xffff : (crc << 1) & 0xffff;
            }
        }
        return crc;
    }

    private static void forcePairDifference(int[] pixels, int stride, int x, int y, int cell, int target) {
        int avgA = averageY(pixels, stride, x, y, cell);
        int avgB = averageY(pixels, stride, x + cell, y, cell);
        int shift = (target - (avgA - avgB)) / 2;
        adjustCell(pixels, stride, x, y, cell, shift);
        adjustCell(pixels, stride, x + cell, y, cell, -shift);
    }

    private static int averageY(int[] pixels, int stride, int x, int y, int cell) {
        int sum = 0;
        for (int yy = 0; yy < cell; yy++) {
            int offset = (y + yy) * stride + x;
            for (int xx = 0; xx < cell; xx++) sum += luma(pixels[offset + xx]);
        }
        return sum / (cell * cell);
    }

    private static void adjustCell(int[] pixels, int stride, int x, int y, int cell, int amount) {
        for (int yy = 0; yy < cell; yy++) {
            int offset = (y + yy) * stride + x;
            for (int xx = 0; xx < cell; xx++) {
                int index = offset + xx;
                int color = pixels[index];
                int r = clamp(((color >> 16) & 0xff) + amount);
                int g = clamp(((color >> 8) & 0xff) + amount);
                int b = clamp((color & 0xff) + amount);
                pixels[index] = (color & 0xff000000) | (r << 16) | (g << 8) | b;
            }
        }
    }

    private static int clamp(int value) { return Math.max(0, Math.min(255, value)); }

    private static int luma(int color) {
        return (((color >> 16) & 0xff) * 77 + ((color >> 8) & 0xff) * 150 + (color & 0xff) * 29) >>> 8;
    }

    public static double calculatePsnr(Bitmap original, Bitmap changed) {
        int width = original.getWidth();
        int height = original.getHeight();
        int[] a = new int[width * height];
        int[] b = new int[width * height];
        original.getPixels(a, 0, width, 0, 0, width, height);
        changed.getPixels(b, 0, width, 0, 0, width, height);
        double squared = 0;
        for (int i = 0; i < a.length; i++) {
            int dr = ((a[i] >> 16) & 255) - ((b[i] >> 16) & 255);
            int dg = ((a[i] >> 8) & 255) - ((b[i] >> 8) & 255);
            int db = (a[i] & 255) - (b[i] & 255);
            squared += dr * dr + dg * dg + db * db;
        }
        double mse = squared / (a.length * 3.0);
        return mse == 0 ? 99.0 : 10.0 * Math.log10((255.0 * 255.0) / mse);
    }

    private static final class IntegralLuma {
        final int width;
        final int height;
        final int[] integral;

        IntegralLuma(Bitmap bitmap) {
            width = bitmap.getWidth();
            height = bitmap.getHeight();
            int[] pixels = new int[width * height];
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height);
            integral = new int[(width + 1) * (height + 1)];
            int stride = width + 1;
            for (int y = 1; y <= height; y++) {
                int rowSum = 0;
                int src = (y - 1) * width;
                int dst = y * stride;
                int prev = (y - 1) * stride;
                for (int x = 1; x <= width; x++) {
                    rowSum += luma(pixels[src + x - 1]);
                    integral[dst + x] = integral[prev + x] + rowSum;
                }
            }
        }

        int average(int x, int y, int size) {
            int stride = width + 1;
            int x2 = x + size;
            int y2 = y + size;
            long sum = (long) integral[y2 * stride + x2] - integral[y * stride + x2]
                    - integral[y2 * stride + x] + integral[y * stride + x];
            return (int) (sum / (size * size));
        }
    }
}
