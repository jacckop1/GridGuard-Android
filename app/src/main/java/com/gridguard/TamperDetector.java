package com.gridguard;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

/** Compares a suspected image against the saved coarse reference and paints changed 16x16 blocks red. */
public final class TamperDetector {
    private TamperDetector() {}

    public static final class Result {
        public final boolean aligned;
        public final int changedBlocks;
        public final int totalBlocks;
        public final float percent;
        public final double alignmentError;
        public final int offsetX;
        public final int offsetY;
        public final Bitmap map;

        Result(boolean aligned, int changedBlocks, int totalBlocks, double alignmentError,
               int offsetX, int offsetY, Bitmap map) {
            this.aligned = aligned;
            this.changedBlocks = changedBlocks;
            this.totalBlocks = totalBlocks;
            this.percent = totalBlocks == 0 ? 0 : changedBlocks * 100f / totalBlocks;
            this.alignmentError = alignmentError;
            this.offsetX = offsetX;
            this.offsetY = offsetY;
            this.map = map;
        }
    }

    public static Result inspect(Bitmap suspect, ReferenceFile reference) {
        int width = suspect.getWidth();
        int height = suspect.getHeight();
        int currentGridWidth = (width + ReferenceFile.GRID_CELL_PIXELS - 1) / ReferenceFile.GRID_CELL_PIXELS;
        int currentGridHeight = (height + ReferenceFile.GRID_CELL_PIXELS - 1) / ReferenceFile.GRID_CELL_PIXELS;
        if (currentGridWidth > reference.gridWidth || currentGridHeight > reference.gridHeight) {
            return new Result(false, 0, 0, 999, 0, 0, suspect.copy(Bitmap.Config.ARGB_8888, true));
        }

        byte[] current = coarseLuma(suspect, currentGridWidth, currentGridHeight);
        Alignment alignment = findAlignment(current, currentGridWidth, currentGridHeight,
                reference.luminanceGrid, reference.gridWidth, reference.gridHeight);
        if (alignment.error > 44) {
            return new Result(false, 0, 0, alignment.error,
                    alignment.x * ReferenceFile.GRID_CELL_PIXELS,
                    alignment.y * ReferenceFile.GRID_CELL_PIXELS,
                    suspect.copy(Bitmap.Config.ARGB_8888, true));
        }

        Bitmap map = suspect.copy(Bitmap.Config.ARGB_8888, true);
        Canvas canvas = new Canvas(map);
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setColor(0xA6F04452);
        Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
        border.setColor(0xFFFF5261);
        border.setStyle(Paint.Style.STROKE);
        border.setStrokeWidth(Math.max(1.5f, Math.min(width, height) / 500f));
        int changed = 0;
        int total = 0;
        int cellPixels = ReferenceFile.GRID_CELL_PIXELS;

        for (int top = 0; top < height; top += ReferenceFile.BLOCK_SIZE) {
            for (int left = 0; left < width; left += ReferenceFile.BLOCK_SIZE) {
                int sum = 0;
                int highChanges = 0;
                int maxDifference = 0;
                int count = 0;
                int gridTop = top / cellPixels;
                int gridLeft = left / cellPixels;
                for (int gy = 0; gy < 4 && gridTop + gy < currentGridHeight; gy++) {
                    for (int gx = 0; gx < 4 && gridLeft + gx < currentGridWidth; gx++) {
                        int currentValue = current[(gridTop + gy) * currentGridWidth + gridLeft + gx] & 255;
                        int referenceValue = reference.luminanceGrid[(alignment.y + gridTop + gy)
                                * reference.gridWidth + alignment.x + gridLeft + gx] & 255;
                        int difference = Math.abs(currentValue - referenceValue);
                        sum += difference;
                        maxDifference = Math.max(maxDifference, difference);
                        if (difference >= 42) highChanges++;
                        count++;
                    }
                }
                if (count == 0) continue;
                total++;
                float average = sum / (float) count;
                boolean changedBlock = average >= 17 || (maxDifference >= 58 && highChanges >= 2 && average >= 9);
                if (changedBlock) {
                    changed++;
                    RectF rect = new RectF(left, top, Math.min(width, left + ReferenceFile.BLOCK_SIZE),
                            Math.min(height, top + ReferenceFile.BLOCK_SIZE));
                    canvas.drawRect(rect, fill);
                    canvas.drawRect(rect, border);
                }
            }
        }
        return new Result(true, changed, total, alignment.error,
                alignment.x * cellPixels, alignment.y * cellPixels, map);
    }

    private static byte[] coarseLuma(Bitmap bitmap, int gridWidth, int gridHeight) {
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        int[] pixels = new int[width * height];
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height);
        byte[] grid = new byte[gridWidth * gridHeight];
        for (int gy = 0; gy < gridHeight; gy++) {
            int top = gy * 4;
            int cellHeight = Math.min(4, height - top);
            for (int gx = 0; gx < gridWidth; gx++) {
                int left = gx * 4;
                int cellWidth = Math.min(4, width - left);
                int sum = 0;
                for (int y = 0; y < cellHeight; y++) {
                    int offset = (top + y) * width + left;
                    for (int x = 0; x < cellWidth; x++) sum += luma(pixels[offset + x]);
                }
                grid[gy * gridWidth + gx] = (byte) (sum / (cellWidth * cellHeight));
            }
        }
        return grid;
    }

    private static Alignment findAlignment(byte[] current, int currentWidth, int currentHeight,
                                             byte[] reference, int referenceWidth, int referenceHeight) {
        int maxX = referenceWidth - currentWidth;
        int maxY = referenceHeight - currentHeight;
        if (maxX < 0 || maxY < 0) return new Alignment(0, 0, 999);
        if (maxX == 0 && maxY == 0) return new Alignment(0, 0, meanError(current, currentWidth,
                currentHeight, reference, referenceWidth, 0, 0, 0));

        int sampleStep = Math.max(1, (int) Math.sqrt((currentWidth * (double) currentHeight) / 420.0));
        double best = Double.MAX_VALUE;
        int bestX = 0;
        int bestY = 0;
        for (int oy = 0; oy <= maxY; oy++) {
            for (int ox = 0; ox <= maxX; ox++) {
                long error = 0;
                int count = 0;
                for (int y = sampleStep / 2; y < currentHeight; y += sampleStep) {
                    int cRow = y * currentWidth;
                    int rRow = (oy + y) * referenceWidth + ox;
                    for (int x = sampleStep / 2; x < currentWidth; x += sampleStep) {
                        error += Math.abs((current[cRow + x] & 255) - (reference[rRow + x] & 255));
                        count++;
                    }
                }
                if (count == 0) continue;
                double mean = error / (double) count;
                if (mean < best) {
                    best = mean;
                    bestX = ox;
                    bestY = oy;
                }
            }
        }
        return new Alignment(bestX, bestY, best);
    }

    private static double meanError(byte[] current, int currentWidth, int currentHeight,
                                    byte[] reference, int referenceWidth, int ox, int oy, int step) {
        long error = 0;
        int count = 0;
        for (int y = 0; y < currentHeight; y++) {
            for (int x = 0; x < currentWidth; x++) {
                error += Math.abs((current[y * currentWidth + x] & 255)
                        - (reference[(oy + y) * referenceWidth + ox + x] & 255));
                count++;
            }
        }
        return count == 0 ? 999 : error / (double) count;
    }

    private static int luma(int color) {
        return (((color >> 16) & 255) * 77 + ((color >> 8) & 255) * 150 + (color & 255) * 29) >>> 8;
    }

    private static final class Alignment {
        final int x;
        final int y;
        final double error;
        Alignment(int x, int y, double error) { this.x = x; this.y = y; this.error = error; }
    }
}
