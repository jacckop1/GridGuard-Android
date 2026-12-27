package com.gridguard;

import android.graphics.Bitmap;
import android.util.Base64;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** Sidecar with a coarse grayscale reference grid. It intentionally does not contain the recipient ID. */
public final class ReferenceFile {
    public static final int GRID_CELL_PIXELS = 4;
    public static final int BLOCK_SIZE = 16;

    public final int imageWidth;
    public final int imageHeight;
    public final int watermarkCellSize;
    public final int gridWidth;
    public final int gridHeight;
    public final byte[] luminanceGrid;

    private ReferenceFile(int imageWidth, int imageHeight, int watermarkCellSize,
                          int gridWidth, int gridHeight, byte[] luminanceGrid) {
        this.imageWidth = imageWidth;
        this.imageHeight = imageHeight;
        this.watermarkCellSize = watermarkCellSize;
        this.gridWidth = gridWidth;
        this.gridHeight = gridHeight;
        this.luminanceGrid = luminanceGrid;
    }

    public static ReferenceFile capture(Bitmap bitmap, int watermarkCellSize) {
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        int gridWidth = (width + GRID_CELL_PIXELS - 1) / GRID_CELL_PIXELS;
        int gridHeight = (height + GRID_CELL_PIXELS - 1) / GRID_CELL_PIXELS;
        byte[] grid = new byte[gridWidth * gridHeight];
        int[] pixels = new int[width * height];
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height);
        for (int gy = 0; gy < gridHeight; gy++) {
            int top = gy * GRID_CELL_PIXELS;
            int cellHeight = Math.min(GRID_CELL_PIXELS, height - top);
            for (int gx = 0; gx < gridWidth; gx++) {
                int left = gx * GRID_CELL_PIXELS;
                int cellWidth = Math.min(GRID_CELL_PIXELS, width - left);
                int sum = 0;
                for (int y = 0; y < cellHeight; y++) {
                    int offset = (top + y) * width + left;
                    for (int x = 0; x < cellWidth; x++) sum += luma(pixels[offset + x]);
                }
                grid[gy * gridWidth + gx] = (byte) (sum / (cellWidth * cellHeight));
            }
        }
        return new ReferenceFile(width, height, watermarkCellSize, gridWidth, gridHeight, grid);
    }

    public String toJson() throws IOException, JSONException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(bytes)) {
            gzip.write(luminanceGrid);
        }
        JSONObject json = new JSONObject();
        json.put("format", "GridGuard reference");
        json.put("version", 1);
        json.put("image_width", imageWidth);
        json.put("image_height", imageHeight);
        json.put("watermark_cell_size", watermarkCellSize);
        json.put("signature_cell_pixels", GRID_CELL_PIXELS);
        json.put("tamper_block_pixels", BLOCK_SIZE);
        json.put("signature_grid_width", gridWidth);
        json.put("signature_grid_height", gridHeight);
        json.put("compressed_signature_grid", Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP));
        return json.toString(2);
    }

    public static ReferenceFile fromJson(String text) throws JSONException, IOException {
        JSONObject json = new JSONObject(text);
        if (!"GridGuard reference".equals(json.getString("format")) || json.getInt("version") != 1) {
            throw new JSONException("صيغة ملف المرجع غير مدعومة");
        }
        int width = json.getInt("image_width");
        int height = json.getInt("image_height");
        int cell = json.getInt("watermark_cell_size");
        int gridWidth = json.getInt("signature_grid_width");
        int gridHeight = json.getInt("signature_grid_height");
        if (width < 1 || height < 1 || width > 2048 || height > 2048
                || cell < 2 || cell > 8 || gridWidth != (width + 3) / 4 || gridHeight != (height + 3) / 4) {
            throw new JSONException("بيانات ملف المرجع غير صالحة");
        }
        byte[] compressed = Base64.decode(json.getString("compressed_signature_grid"), Base64.DEFAULT);
        byte[] grid = new byte[gridWidth * gridHeight];
        int offset = 0;
        try (GZIPInputStream gzip = new GZIPInputStream(new ByteArrayInputStream(compressed))) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = gzip.read(buffer)) != -1) {
                if (offset + count > grid.length) throw new IOException("ملف المرجع أكبر من المتوقع");
                System.arraycopy(buffer, 0, grid, offset, count);
                offset += count;
            }
        }
        if (offset != grid.length) throw new IOException("ملف المرجع ناقص أو تالف");
        return new ReferenceFile(width, height, cell, gridWidth, gridHeight, grid);
    }

    private static int luma(int color) {
        return (((color >> 16) & 255) * 77 + ((color >> 8) & 255) * 150 + (color & 255) * 29) >>> 8;
    }
}
