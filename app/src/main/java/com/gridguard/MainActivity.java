package com.gridguard;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.print.PrintAttributes;
import android.print.PrintManager;
import android.view.Gravity;
import android.view.View;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONException;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private static final int REQ_EMBED_IMAGE = 10;
    private static final int REQ_SUSPECT_IMAGE = 11;
    private static final int REQ_REFERENCE = 12;
    private static final int REQ_SAVE_MARKED = 13;
    private static final int REQ_SAVE_REFERENCE = 14;
    private static final int REQ_SAVE_MAP = 15;
    private static final int REQ_SAVE_REPORT = 16;

    private static final int BG = Color.rgb(11, 18, 27);
    private static final int PANEL = Color.rgb(18, 29, 41);
    private static final int PANEL_ALT = Color.rgb(26, 41, 56);
    private static final int ACCENT = Color.rgb(54, 214, 193);
    private static final int TEXT = Color.rgb(237, 245, 248);
    private static final int MUTED = Color.rgb(159, 176, 188);
    private static final int RED = Color.rgb(240, 68, 82);

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private LinearLayout page;
    private Bitmap sourceBitmap;
    private Bitmap markedBitmap;
    private Bitmap simulationSourceBitmap;
    private Bitmap suspectBitmap;
    private ReferenceFile referenceFile;
    private WatermarkEngine.EmbedResult embedResult;
    private WatermarkEngine.ExtractionResult extractionResult;
    private TamperDetector.Result tamperResult;
    private String reportText = "";
    private String simulationLabel = "";
    private boolean inspectionBusy;
    private EditText recipientInput;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        getWindow().getDecorView().setSystemUiVisibility(0);
        showHome();
    }

    private void showHome() {
        newPage("GridGuard", "حماية الصور الرقمية وتتبع مصدر التسريب");
        LinearLayout hero = card();
        addText(hero, "علامة مائية غير مرئية، وفحص واضح", 21, TEXT, true);
        addText(hero, "تضمين معرّف المستلم داخل الصورة، ثم محاكاة القص والضغط والتعديل الموضعي وقياس الكتل المتغيرة.", 14, MUTED, false);
        page.addView(hero);

        LinearLayout stats = row();
        addMetric(stats, "01", "تضمين موزع");
        addMetric(stats, "02", "استخراج المعرّف");
        addMetric(stats, "03", "خريطة التلاعب");
        page.addView(stats);

        addButton(page, "ابدأ التضمين", ACCENT, Color.rgb(7, 22, 29), v -> showEmbed());
        addButton(page, "افحص صورة مسرّبة", PANEL_ALT, TEXT, v -> showInspect());
        addButton(page, "تشغيل تجربة اللجنة كاملة", Color.rgb(41, 86, 98), TEXT, v -> runCommitteeDemo());

        LinearLayout note = card();
        addText(note, "طريقة العرض", 16, ACCENT, true);
        addText(note, "جرّب صورة من جهازك أو افتح التجربة المولّدة داخل التطبيق. العلامة المائية تُقرأ من الصورة، وملف .ggref يحفظ مرجع الكتل للمقارنة.", 13, MUTED, false);
        page.addView(note);
    }

    private void showEmbed() {
        newPage("تضمين العلامة", "أضف معرّف المستلم إلى صورة فعلية");
        recipientInput = new EditText(this);
        recipientInput.setSingleLine(true);
        recipientInput.setTextColor(TEXT);
        recipientInput.setHintTextColor(MUTED);
        recipientInput.setHint("مثال: REC-104");
        recipientInput.setTextSize(16);
        recipientInput.setPadding(dp(16), dp(13), dp(16), dp(13));
        recipientInput.setBackground(roundDrawable(PANEL_ALT, 14));
        recipientInput.setText("REC-104");
        recipientInput.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        page.addView(recipientInput, matchWrap());

        addButton(page, "اختيار صورة من الجهاز", PANEL_ALT, TEXT, v -> chooseImage(REQ_EMBED_IMAGE));
        addButton(page, "استخدام صورة اختبار مولّدة", PANEL_ALT, TEXT, v -> {
            sourceBitmap = ImageOperations.createDemoImage();
            embedResult = null;
            showEmbed();
        });
        addPreview(page, sourceBitmap, "ما تم اختيار صورة بعد");
        addButton(page, "ضمّن المعرّف واحسب PSNR", ACCENT, Color.rgb(7, 22, 29), v -> embedCurrentImage());

        if (embedResult != null) {
            LinearLayout result = card();
            addText(result, "اكتمل التضمين", 17, ACCENT, true);
            addText(result, String.format(Locale.US, "PSNR: %.2f dB", embedResult.psnr), 17, TEXT, true);
            addText(result, "حجم الخلية: " + embedResult.cellSize + "px  •  تكرارات العلامة: " + embedResult.repetitions, 13, MUTED, false);
            addText(result, "ملف المرجع لا يحتوي معرّف المستلم؛ يُستخدم لمقارنة الصورة عند الفحص.", 12, MUTED, false);
            page.addView(result);
            addButton(page, "حفظ الصورة المدمجة PNG", PANEL_ALT, TEXT, v -> saveImage(REQ_SAVE_MARKED));
            addButton(page, "حفظ ملف المرجع .ggref", PANEL_ALT, TEXT, v -> saveReference());
            addButton(page, "انتقل إلى الفحص والمحاكاة", Color.rgb(41, 86, 98), TEXT, v -> showInspect());
        }
    }

    private void showInspect() {
        newPage("فحص التسريب", "استخراج المعرّف وتحديد الكتل المتغيرة");
        addButton(page, "اختيار الصورة المشتبه بها", PANEL_ALT, TEXT, v -> chooseImage(REQ_SUSPECT_IMAGE));
        addButton(page, "اختيار ملف المرجع .ggref", PANEL_ALT, TEXT, v -> chooseReference());

        LinearLayout sourceInfo = card();
        addText(sourceInfo, "المدخلات", 15, ACCENT, true);
        addText(sourceInfo, (suspectBitmap == null ? "الصورة: غير محددة" : "الصورة: جاهزة للفحص")
                + "\n" + (referenceFile == null ? "المرجع: غير محدد" : "المرجع: " + referenceFile.imageWidth + " × " + referenceFile.imageHeight), 13, MUTED, false);
        page.addView(sourceInfo);
        addPreview(page, suspectBitmap, "اختَر الصورة التي تريد فحصها");

        LinearLayout simulations = card();
        addText(simulations, "محاكاة تغييرات", 16, TEXT, true);
        addText(simulations, "كل تجربة تبدأ من الصورة الأساسية المحددة، حتى تقدر تقارن نتيجة كل نوع لوحده.", 12, MUTED, false);
        addButton(simulations, "قصّ مركزي", PANEL_ALT, TEXT, v -> simulate("قصّ مركزي", ImageOperations::simulateCrop));
        addButton(simulations, "ضغط JPEG بجودة 52", PANEL_ALT, TEXT, v -> simulate("ضغط JPEG بجودة 52", b -> ImageOperations.simulateJpegCompression(b, 52)));
        addButton(simulations, "تعديل موضعي تجريبي", PANEL_ALT, TEXT, v -> simulate("تعديل موضعي", ImageOperations::simulateLocalTamper));
        if (!simulationLabel.isEmpty()) addText(simulations, "آخر محاكاة: " + simulationLabel, 12, ACCENT, true);
        page.addView(simulations);

        Button inspect = addButton(page, inspectionBusy ? "جاري الفحص…" : "ابدأ الفحص", ACCENT,
                Color.rgb(7, 22, 29), v -> inspectCurrentImage());
        inspect.setEnabled(!inspectionBusy);
        inspect.setAlpha(inspectionBusy ? 0.65f : 1f);

        if (tamperResult != null || extractionResult != null) {
            if (extractionResult != null) {
                LinearLayout extracted = card();
                addText(extracted, extractionResult.confirmed ? "المعرّف المستخرج" : "مصدر غير مؤكد", 16,
                        extractionResult.confirmed ? ACCENT : RED, true);
                addText(extracted, extractionResult.confirmed ? extractionResult.recipientId : extractionResult.message,
                        18, TEXT, true);
                if (extractionResult.confirmed) addText(extracted, "تأكيد CRC  •  ثقة البتات " + extractionResult.confidence + "%", 12, MUTED, false);
                page.addView(extracted);
            }
            if (tamperResult != null) {
                LinearLayout report = card();
                addText(report, "خريطة تحديد التلاعب", 16, TEXT, true);
                if (tamperResult.aligned) {
                    addText(report, tamperResult.changedBlocks + " من " + tamperResult.totalBlocks + " كتلة متغيرة", 16, TEXT, true);
                    addText(report, String.format(Locale.US, "نسبة التغيير: %.2f%%", tamperResult.percent), 14, ACCENT, true);
                    if (tamperResult.offsetX != 0 || tamperResult.offsetY != 0) {
                        addText(report, "تمت محاذاة القص عند x=" + tamperResult.offsetX + "px, y=" + tamperResult.offsetY + "px", 12, MUTED, false);
                    }
                    addText(report, "اللون الأحمر يحدد الكتل التي تجاوز اختلافها حد المقارنة.", 12, MUTED, false);
                } else {
                    addText(report, "تعذرت محاذاة الصورة مع المرجع. تحقق من اختيار المرجع الصحيح أو من عدم تغيير أبعاد الصورة.", 13, RED, false);
                }
                page.addView(report);
                addPreview(page, tamperResult.map, "خريطة التلاعب");
                if (tamperResult.aligned) {
                    addButton(page, "حفظ خريطة التلاعب PNG", PANEL_ALT, TEXT, v -> saveImage(REQ_SAVE_MAP));
                }
                addButton(page, "حفظ التقرير TXT", PANEL_ALT, TEXT, v -> saveReport());
                addButton(page, "طباعة التقرير", PANEL_ALT, TEXT, v -> printReport());
            }
        }
    }

    private void embedCurrentImage() {
        if (sourceBitmap == null) {
            toast("اختَر صورة أولاً");
            return;
        }
        String id = recipientInput == null ? "REC-104" : recipientInput.getText().toString().trim();
        try {
            embedResult = WatermarkEngine.embed(sourceBitmap, id);
            markedBitmap = embedResult.bitmap;
            referenceFile = ReferenceFile.capture(markedBitmap, embedResult.cellSize);
            simulationSourceBitmap = markedBitmap;
            suspectBitmap = markedBitmap;
            simulationLabel = "";
            extractionResult = null;
            tamperResult = null;
            showEmbed();
            toast("تم تضمين " + id + " بنجاح");
        } catch (Exception e) {
            toast(e.getMessage() == null ? "تعذر تضمين العلامة" : e.getMessage());
        }
    }

    private void simulate(String label, BitmapTransform transform) {
        if (simulationSourceBitmap == null) {
            if (suspectBitmap != null) simulationSourceBitmap = suspectBitmap;
            else {
                toast("اختَر صورة مشتبه بها أولاً");
                return;
            }
        }
        try {
            suspectBitmap = transform.apply(simulationSourceBitmap);
            simulationLabel = label;
            tamperResult = null;
            extractionResult = null;
            showInspect();
            toast("اكتملت محاكاة " + label);
        } catch (Exception e) {
            toast("تعذرت المحاكاة: " + e.getMessage());
        }
    }

    private void inspectCurrentImage() {
        if (suspectBitmap == null) {
            toast("اختَر صورة للفحص أولاً");
            return;
        }
        inspectionBusy = true;
        showInspect();
        final Bitmap image = suspectBitmap;
        final ReferenceFile ref = referenceFile;
        worker.execute(() -> {
            WatermarkEngine.ExtractionResult extracted = WatermarkEngine.extract(image,
                    ref == null ? 0 : ref.watermarkCellSize);
            TamperDetector.Result detected = ref == null ? null : TamperDetector.inspect(image, ref);
            runOnUiThread(() -> {
                extractionResult = extracted;
                tamperResult = detected;
                reportText = buildReport(extracted, detected);
                inspectionBusy = false;
                showInspect();
            });
        });
    }

    private String buildReport(WatermarkEngine.ExtractionResult extracted, TamperDetector.Result detected) {
        StringBuilder text = new StringBuilder();
        text.append("GridGuard — تقرير فحص صورة\n");
        text.append("التاريخ: ").append(new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date())).append("\n");
        text.append("المحاكاة: ").append(simulationLabel.isEmpty() ? "صورة مدخلة" : simulationLabel).append("\n");
        text.append("معرّف المستلم: ").append(extracted != null && extracted.confirmed ? extracted.recipientId : "غير مؤكد").append("\n");
        text.append("حالة الاستخراج: ").append(extracted != null && extracted.confirmed ? "مؤكد بواسطة CRC" : "غير مؤكد").append("\n");
        if (detected == null) text.append("خريطة الكتل: لم يُحمّل ملف مرجع\n");
        else if (!detected.aligned) text.append("خريطة الكتل: تعذرت المحاذاة مع المرجع\n");
        else {
            text.append("الكتل المتغيرة: ").append(detected.changedBlocks).append(" / ").append(detected.totalBlocks).append("\n");
            text.append(String.format(Locale.US, "نسبة التغيير: %.2f%%\n", detected.percent));
            text.append("إزاحة المحاذاة: x=").append(detected.offsetX).append(" px, y=").append(detected.offsetY).append(" px\n");
        }
        text.append("\nGridGuard نموذج تعليمي عملي، ونتيجة الفحص تعتمد على جودة الصورة وملف المرجع.");
        return text.toString();
    }

    private void runCommitteeDemo() {
        try {
            Bitmap original = ImageOperations.createDemoImage();
            WatermarkEngine.EmbedResult embedded = WatermarkEngine.embed(original, "REC-104");
            markedBitmap = embedded.bitmap;
            embedResult = embedded;
            referenceFile = ReferenceFile.capture(markedBitmap, embedded.cellSize);
            simulationSourceBitmap = markedBitmap;
            suspectBitmap = ImageOperations.simulateLocalTamper(markedBitmap);
            simulationLabel = "تعديل موضعي تجريبي";
            extractionResult = null;
            tamperResult = null;
            showInspect();
            inspectCurrentImage();
        } catch (Exception e) {
            toast("تعذرت تجربة اللجنة: " + e.getMessage());
        }
    }

    private void chooseImage(int requestCode) {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        startActivityForResult(intent, requestCode);
    }

    private void chooseReference() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/json", "text/plain"});
        startActivityForResult(intent, REQ_REFERENCE);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        try {
            if (requestCode == REQ_EMBED_IMAGE) {
                sourceBitmap = decodeBitmap(uri);
                embedResult = null;
                showEmbed();
            } else if (requestCode == REQ_SUSPECT_IMAGE) {
                suspectBitmap = decodeBitmap(uri);
                simulationSourceBitmap = suspectBitmap;
                extractionResult = null;
                tamperResult = null;
                simulationLabel = "";
                showInspect();
            } else if (requestCode == REQ_REFERENCE) {
                String json = readText(uri);
                referenceFile = ReferenceFile.fromJson(json);
                tamperResult = null;
                extractionResult = null;
                showInspect();
                toast("تم تحميل ملف المرجع");
            } else if (requestCode == REQ_SAVE_MARKED) {
                writeBitmap(uri, markedBitmap);
                toast("تم حفظ الصورة المدمجة");
            } else if (requestCode == REQ_SAVE_MAP) {
                if (tamperResult != null && tamperResult.map != null) writeBitmap(uri, tamperResult.map);
                toast("تم حفظ خريطة التلاعب");
            } else if (requestCode == REQ_SAVE_REFERENCE) {
                if (referenceFile != null) writeText(uri, referenceFile.toJson());
                toast("تم حفظ ملف المرجع");
            } else if (requestCode == REQ_SAVE_REPORT) {
                writeText(uri, reportText);
                toast("تم حفظ التقرير");
            }
        } catch (Exception e) {
            toast("تعذر إكمال العملية: " + (e.getMessage() == null ? "خطأ بالملف" : e.getMessage()));
        }
    }

    private Bitmap decodeBitmap(Uri uri) throws Exception {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream stream = getContentResolver().openInputStream(uri)) {
            if (stream == null) throw new IllegalStateException("تعذر فتح الصورة");
            BitmapFactory.decodeStream(stream, null, bounds);
        }
        int sample = 1;
        while (Math.max(bounds.outWidth / sample, bounds.outHeight / sample) > 1600) sample *= 2;
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sample;
        options.inPreferredConfig = Bitmap.Config.ARGB_8888;
        try (InputStream stream = getContentResolver().openInputStream(uri)) {
            Bitmap bitmap = BitmapFactory.decodeStream(stream, null, options);
            if (bitmap == null) throw new IllegalArgumentException("صيغة الصورة غير مدعومة");
            return bitmap.copy(Bitmap.Config.ARGB_8888, true);
        }
    }

    private String readText(Uri uri) throws Exception {
        try (InputStream stream = getContentResolver().openInputStream(uri);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            if (stream == null) throw new IllegalStateException("تعذر فتح الملف");
            byte[] buffer = new byte[8192];
            int count;
            while ((count = stream.read(buffer)) != -1) {
                if (output.size() + count > 12_000_000) throw new IllegalArgumentException("ملف المرجع أكبر من الحد");
                output.write(buffer, 0, count);
            }
            return output.toString(StandardCharsets.UTF_8.name());
        }
    }

    private void saveImage(int requestCode) {
        if (requestCode == REQ_SAVE_MARKED && markedBitmap == null) { toast("ماكو صورة مدمجة للحفظ"); return; }
        if (requestCode == REQ_SAVE_MAP && (tamperResult == null || tamperResult.map == null)) { toast("شغّل الفحص أولاً"); return; }
        String name = requestCode == REQ_SAVE_MAP ? "GridGuard-tamper-map.png" : "GridGuard-watermarked.png";
        createDocument(requestCode, "image/png", name);
    }

    private void saveReference() {
        if (referenceFile == null) { toast("ضمّن صورة أولاً"); return; }
        createDocument(REQ_SAVE_REFERENCE, "application/json", "GridGuard-reference.ggref");
    }

    private void saveReport() {
        if (reportText.isEmpty()) { toast("شغّل الفحص أولاً"); return; }
        createDocument(REQ_SAVE_REPORT, "text/plain", "GridGuard-report.txt");
    }

    private void createDocument(int requestCode, String mime, String fileName) {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(mime);
        intent.putExtra(Intent.EXTRA_TITLE, fileName);
        startActivityForResult(intent, requestCode);
    }

    private void writeBitmap(Uri uri, Bitmap bitmap) throws Exception {
        if (bitmap == null) throw new IllegalStateException("الصورة غير موجودة");
        try (OutputStream output = getContentResolver().openOutputStream(uri, "w")) {
            if (output == null || !bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                throw new IllegalStateException("تعذر كتابة الصورة");
            }
        }
    }

    private void writeText(Uri uri, String text) throws Exception {
        try (OutputStream output = getContentResolver().openOutputStream(uri, "w")) {
            if (output == null) throw new IllegalStateException("تعذر كتابة الملف");
            output.write(text.getBytes(StandardCharsets.UTF_8));
        }
    }

    private void printReport() {
        if (reportText.isEmpty()) { toast("شغّل الفحص أولاً"); return; }
        WebView web = new WebView(this);
        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView view, String url) {
                PrintManager manager = (PrintManager) getSystemService(PRINT_SERVICE);
                if (manager != null) manager.print("GridGuard report", view.createPrintDocumentAdapter("GridGuard report"),
                        new PrintAttributes.Builder().setColorMode(PrintAttributes.COLOR_MODE_COLOR).build());
            }
        });
        String escaped = reportText.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\n", "<br>");
        web.loadDataWithBaseURL(null, "<html dir='rtl'><meta charset='utf-8'><body style='font:20px sans-serif;padding:32px;color:#17212b'>"
                + "<h2>GridGuard — تقرير فحص صورة</h2><p>" + escaped + "</p></body></html>", "text/html", "UTF-8", null);
    }

    private void newPage(String title, String subtitle) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setBackgroundColor(BG);
        root.setPadding(dp(16), dp(10), dp(16), dp(10));

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView brand = makeText("GG", 17, Color.rgb(7, 22, 29), true);
        brand.setGravity(Gravity.CENTER);
        brand.setBackground(roundDrawable(ACCENT, 13));
        top.addView(brand, new LinearLayout.LayoutParams(dp(44), dp(44)));
        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setPadding(dp(12), 0, 0, 0);
        labels.addView(makeText(title, 21, TEXT, true));
        labels.addView(makeText(subtitle, 12, MUTED, false));
        top.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(top);

        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        nav.setPadding(0, dp(14), 0, dp(9));
        nav.addView(navButton("الرئيسية", this::showHome));
        nav.addView(navButton("تضمين", this::showEmbed));
        nav.addView(navButton("فحص", this::showInspect));
        root.addView(nav);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        page.setPadding(0, dp(4), 0, dp(20));
        scroll.addView(page);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
    }

    private Button navButton(String label, Runnable action) {
        Button button = new Button(this);
        button.setText(label);
        button.setTextSize(12);
        button.setTextColor(MUTED);
        button.setAllCaps(false);
        button.setMinHeight(dp(40));
        button.setPadding(dp(3), 0, dp(3), 0);
        button.setBackground(roundDrawable(BG, 10));
        button.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(40), 1);
        params.setMargins(dp(3), 0, dp(3), 0);
        button.setLayoutParams(params);
        return button;
    }

    private LinearLayout card() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setPadding(dp(16), dp(15), dp(16), dp(15));
        box.setBackground(roundDrawable(PANEL, 18));
        LinearLayout.LayoutParams params = matchWrap();
        params.bottomMargin = dp(12);
        box.setLayoutParams(params);
        return box;
    }

    private LinearLayout row() {
        LinearLayout line = new LinearLayout(this);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout.LayoutParams params = matchWrap();
        params.bottomMargin = dp(12);
        line.setLayoutParams(params);
        return line;
    }

    private void addMetric(LinearLayout parent, String number, String label) {
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setPadding(dp(10), dp(13), dp(10), dp(13));
        item.setBackground(roundDrawable(PANEL_ALT, 14));
        item.addView(makeText(number, 18, ACCENT, true));
        item.addView(makeText(label, 11, MUTED, false));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
        params.setMargins(dp(3), 0, dp(3), 0);
        parent.addView(item, params);
    }

    private void addText(LinearLayout parent, String value, int size, int color, boolean bold) {
        TextView text = makeText(value, size, color, bold);
        text.setPadding(0, dp(3), 0, dp(6));
        parent.addView(text, matchWrap());
    }

    private TextView makeText(String value, int size, int color, boolean bold) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(color);
        text.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        text.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG_RTL);
        if (bold) text.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return text;
    }

    private Button addButton(LinearLayout parent, String label, int background, int foreground,
                             View.OnClickListener listener) {
        Button button = new Button(this);
        button.setText(label);
        button.setTextColor(foreground);
        button.setTextSize(14);
        button.setAllCaps(false);
        button.setGravity(Gravity.CENTER);
        button.setMinHeight(dp(48));
        button.setPadding(dp(12), dp(7), dp(12), dp(7));
        button.setBackground(roundDrawable(background, 14));
        button.setOnClickListener(listener);
        LinearLayout.LayoutParams params = matchWrap();
        params.bottomMargin = dp(9);
        parent.addView(button, params);
        return button;
    }

    private void addPreview(LinearLayout parent, Bitmap bitmap, String emptyText) {
        LinearLayout box = new LinearLayout(this);
        box.setGravity(Gravity.CENTER);
        box.setBackground(roundDrawable(PANEL, 18));
        box.setClipToOutline(true);
        if (bitmap == null) {
            TextView empty = makeText(emptyText, 13, MUTED, false);
            empty.setGravity(Gravity.CENTER);
            box.addView(empty, new LinearLayout.LayoutParams(-1, dp(190)));
        } else {
            ImageView image = new ImageView(this);
            image.setImageBitmap(bitmap);
            image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            image.setContentDescription("معاينة الصورة");
            box.addView(image, new LinearLayout.LayoutParams(-1, dp(230)));
        }
        LinearLayout.LayoutParams params = matchWrap();
        params.bottomMargin = dp(12);
        parent.addView(box, params);
    }

    private GradientDrawable roundDrawable(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        return drawable;
    }

    private LinearLayout.LayoutParams matchWrap() { return new LinearLayout.LayoutParams(-1, -2); }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private void toast(String text) { Toast.makeText(this, text, Toast.LENGTH_LONG).show(); }

    @Override protected void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }

    private interface BitmapTransform { Bitmap apply(Bitmap source); }
}
