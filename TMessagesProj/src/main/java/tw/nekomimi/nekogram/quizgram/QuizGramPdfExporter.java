package tw.nekomimi.nekogram.quizgram;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Generates clean, Unicode/Devanagari-friendly A4 study PDFs using Android's
 * built-in PdfDocument + StaticLayout (zero external dependencies) and saves
 * them straight to public Downloads/QuizGram_*.pdf.
 */
public final class QuizGramPdfExporter {

    private static final int PAGE_WIDTH = 595;   // A4 width in PostScript points (72 dpi)
    private static final int PAGE_HEIGHT = 842;  // A4 height in PostScript points (72 dpi)
    private static final int MARGIN_X = 40;
    private static final int MARGIN_TOP = 64;
    private static final int MARGIN_BOTTOM = 44;

    public static final class ExportResult {
        public final boolean success;
        public final Uri uri;
        public final String displayPath;
        public final String error;

        public ExportResult(boolean success, Uri uri, String displayPath, String error) {
            this.success = success;
            this.uri = uri;
            this.displayPath = displayPath;
            this.error = error;
        }
    }

    private QuizGramPdfExporter() {
    }

    public static int countPages(String content) {
        if (content == null || content.trim().isEmpty()) {
            return 0;
        }
        int contentWidth = PAGE_WIDTH - (MARGIN_X * 2);
        int maxContentHeight = PAGE_HEIGHT - MARGIN_TOP - MARGIN_BOTTOM;
        TextPaint bodyPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        bodyPaint.setColor(0xFF1F2937);
        bodyPaint.setTextSize(11.5f);
        String normalized = content.replace("\r\n", "\n").replace("\r", "\n");
        StaticLayout fullLayout = buildLayout(normalized, bodyPaint, contentWidth);
        int totalLines = fullLayout.getLineCount();
        int pages = 0;
        int startLine = 0;
        while (startLine < totalLines) {
            int startY = fullLayout.getLineTop(startLine);
            int endLine = startLine;
            while (endLine < totalLines) {
                int bottomY = fullLayout.getLineBottom(endLine);
                if (endLine > startLine && (bottomY - startY) > maxContentHeight) {
                    break;
                }
                endLine++;
            }
            startLine = endLine;
            pages++;
        }
        return pages;
    }

    public static ExportResult exportTextToPdf(Context context, String title, String content) {
        if (context == null || content == null || content.trim().isEmpty()) {
            return new ExportResult(false, null, null, "Nothing to export.");
        }

        String safeTitle = (title == null || title.trim().isEmpty()) ? "QuizGram Study Notes" : title.trim();
        String timestamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
        String displayDate = new SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US).format(new Date());
        String fileName = "QuizGram_Notes_" + timestamp + ".pdf";

        PdfDocument document = new PdfDocument();
        try {
            int contentWidth = PAGE_WIDTH - (MARGIN_X * 2);
            int maxContentHeight = PAGE_HEIGHT - MARGIN_TOP - MARGIN_BOTTOM;

            TextPaint bodyPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            bodyPaint.setColor(0xFF1F2937);
            bodyPaint.setTextSize(11.5f);

            Paint headerBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            headerBgPaint.setColor(0xFF2B6CB0);

            Paint headerTitlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            headerTitlePaint.setColor(Color.WHITE);
            headerTitlePaint.setTextSize(14f);
            headerTitlePaint.setFakeBoldText(true);

            Paint headerSubPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            headerSubPaint.setColor(0xFFE2E8F0);
            headerSubPaint.setTextSize(8.5f);

            Paint footerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            footerPaint.setColor(0xFF6B7280);
            footerPaint.setTextSize(8.5f);

            Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            linePaint.setColor(0xFFE5E7EB);
            linePaint.setStrokeWidth(0.75f);

            String normalized = content.replace("\r\n", "\n").replace("\r", "\n");
            StaticLayout fullLayout = buildLayout(normalized, bodyPaint, contentWidth);
            int totalLines = fullLayout.getLineCount();

            int pageNumber = 1;
            int startLine = 0;

            while (startLine < totalLines) {
                int startY = fullLayout.getLineTop(startLine);
                int endLine = startLine;
                while (endLine < totalLines) {
                    int bottomY = fullLayout.getLineBottom(endLine);
                    if (endLine > startLine && (bottomY - startY) > maxContentHeight) {
                        break;
                    }
                    endLine++;
                }

                PdfDocument.PageInfo pageInfo = new PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create();
                PdfDocument.Page page = document.startPage(pageInfo);
                Canvas canvas = page.getCanvas();
                canvas.drawColor(Color.WHITE);

                // Clean top header bar
                canvas.drawRect(0, 0, PAGE_WIDTH, 46, headerBgPaint);
                String trimmedTitle = safeTitle.length() > 54 ? safeTitle.substring(0, 51) + "..." : safeTitle;
                canvas.drawText(trimmedTitle, MARGIN_X, 24, headerTitlePaint);
                canvas.drawText("QuizGram AI · Created by Keshav Singh · " + displayDate, MARGIN_X, 38, headerSubPaint);

                // Slice lines cleanly onto this page
                int startChar = fullLayout.getLineStart(startLine);
                int endChar = fullLayout.getLineEnd(Math.max(startLine, endLine - 1));
                String slice = normalized.substring(startChar, Math.min(endChar, normalized.length()));
                StaticLayout pageLayout = buildLayout(slice, bodyPaint, contentWidth);

                canvas.save();
                canvas.translate(MARGIN_X, MARGIN_TOP);
                pageLayout.draw(canvas);
                canvas.restore();

                // Clean footer
                canvas.drawLine(MARGIN_X, PAGE_HEIGHT - 28, PAGE_WIDTH - MARGIN_X, PAGE_HEIGHT - 28, linePaint);
                canvas.drawText("Made with effort by Keshav Singh · QuizGram AI", MARGIN_X, PAGE_HEIGHT - 15, footerPaint);
                String pgLabel = "Page " + pageNumber;
                float pgW = footerPaint.measureText(pgLabel);
                canvas.drawText(pgLabel, PAGE_WIDTH - MARGIN_X - pgW, PAGE_HEIGHT - 15, footerPaint);

                document.finishPage(page);
                startLine = endLine;
                pageNumber++;
            }

            return savePdfDocument(context, document, fileName);
        } catch (Throwable t) {
            return new ExportResult(false, null, null, t.getMessage() != null ? t.getMessage() : "PDF export failed.");
        } finally {
            try {
                document.close();
            } catch (Throwable ignored) {
            }
        }
    }

    public static void sharePdf(Context context, Uri pdfUri, String title) {
        if (context == null || pdfUri == null) {
            return;
        }
        try {
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType("application/pdf");
            intent.putExtra(Intent.EXTRA_STREAM, pdfUri);
            intent.putExtra(Intent.EXTRA_SUBJECT, title != null ? title : "QuizGram Study Notes");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            context.startActivity(Intent.createChooser(intent, "Share Study PDF"));
        } catch (Throwable ignored) {
        }
    }

    private static StaticLayout buildLayout(String text, TextPaint paint, int width) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            return StaticLayout.Builder.obtain(text, 0, text.length(), paint, width)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setLineSpacing(2.5f, 1.22f)
                    .setIncludePad(false)
                    .build();
        }
        //noinspection deprecation
        return new StaticLayout(text, paint, width, Layout.Alignment.ALIGN_NORMAL, 1.22f, 2.5f, false);
    }

    private static ExportResult savePdfDocument(Context context, PdfDocument document, String fileName) throws Exception {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContentResolver resolver = context.getContentResolver();
            ContentValues values = new ContentValues();
            values.put(MediaStore.Downloads.DISPLAY_NAME, fileName);
            values.put(MediaStore.Downloads.MIME_TYPE, "application/pdf");
            values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
            Uri uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            if (uri != null) {
                OutputStream os = null;
                try {
                    os = resolver.openOutputStream(uri, "wt");
                    if (os != null) {
                        document.writeTo(os);
                        os.flush();
                        return new ExportResult(true, uri, "Downloads/" + fileName, null);
                    }
                } finally {
                    if (os != null) {
                        os.close();
                    }
                }
            }
        }
        File ext = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        if (ext == null) {
            ext = context.getFilesDir();
        }
        if (!ext.exists()) {
            //noinspection ResultOfMethodCallIgnored
            ext.mkdirs();
        }
        File outFile = new File(ext, fileName);
        FileOutputStream fos = new FileOutputStream(outFile);
        try {
            document.writeTo(fos);
            fos.flush();
        } finally {
            fos.close();
        }
        return new ExportResult(true, Uri.fromFile(outFile), outFile.getAbsolutePath(), null);
    }
}
