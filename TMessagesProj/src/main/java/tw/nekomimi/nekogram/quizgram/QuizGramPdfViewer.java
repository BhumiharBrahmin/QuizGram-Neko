package tw.nekomimi.nekogram.quizgram;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.drawable.GradientDrawable;
import android.graphics.pdf.PdfRenderer;
import android.os.ParcelFileDescriptor;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

import java.io.File;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Polished native-themed Floating PiP In-App PDF Viewer for QuizGram-Neko.
 * Created for Keshav Singh — uses native Android PdfRenderer (zero APK bloat).
 * Features:
 * - Sleek rounded card chooser matching Telegram Light/Dark theme
 * - Draggable phone-sized floating window on tablets (quizzes stay usable behind it)
 * - SeekBar page scrubber, double-tap zoom, Prev/Next, Jump to page
 * - Auto-remembers last read page & bookmarked pages per PDF
 * - Normal / Sepia / Night Invert reading modes, Compact/Phone/Max sizes, minimize pill
 */
public final class QuizGramPdfViewer {

    private static final String PREFS = "quizgram_pdf_viewer";
    private static final ExecutorService renderExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "QuizGram-PdfRender");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });

    private static View activeOverlay;
    private static View activeMiniPill;
    private static PdfRenderer activeRenderer;
    private static ParcelFileDescriptor activePfd;
    private static Bitmap activeBitmap;
    private static volatile boolean bypassChooserOnce = false;

    private QuizGramPdfViewer() {
    }

    private static SharedPreferences getPrefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static String pdfKey(File f, String title) {
        String base = !TextUtils.isEmpty(title) ? title : (f != null ? f.getName() : "doc");
        return base.replaceAll("[^a-zA-Z0-9._-]", "_");
    }

    public static boolean isPdf(File f, String fileName, String mimeType) {
        if ("application/pdf".equalsIgnoreCase(mimeType)) return true;
        if (fileName != null && fileName.toLowerCase(Locale.ROOT).endsWith(".pdf")) return true;
        return f != null && f.getName().toLowerCase(Locale.ROOT).endsWith(".pdf");
    }

    /**
     * Sleek native-themed card chooser: Floating PDF Viewer OR External App.
     */
    public static boolean interceptPdfOpen(Activity activity, File f, String fileName, String mimeType, Runnable openExternalAction) {
        if (bypassChooserOnce) {
            bypassChooserOnce = false;
            return false;
        }
        if (activity == null || f == null || !f.exists() || !isPdf(f, fileName, mimeType)) {
            return false;
        }
        try {
            final String title = !TextUtils.isEmpty(fileName) ? fileName : f.getName();
            final String key = pdfKey(f, title);
            final int lastPage = getPrefs(activity).getInt("last_" + key, 0);

            int bgSurface = Theme.getColor(Theme.key_dialogBackground);
            int bgCard = Theme.getColor(Theme.key_windowBackgroundGray);
            int textPrimary = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText);
            int textMuted = Theme.getColor(Theme.key_windowBackgroundWhiteGrayText);
            int accent = Theme.getColor(Theme.key_featuredStickers_addButton);

            LinearLayout root = new LinearLayout(activity);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setPadding(AndroidUtilities.dp(18), AndroidUtilities.dp(14), AndroidUtilities.dp(18), AndroidUtilities.dp(10));

            // Header badge + filename
            LinearLayout head = new LinearLayout(activity);
            head.setOrientation(LinearLayout.HORIZONTAL);
            head.setGravity(Gravity.CENTER_VERTICAL);
            head.setPadding(0, 0, 0, AndroidUtilities.dp(14));

            TextView badge = new TextView(activity);
            badge.setText("PDF");
            badge.setTextColor(Color.WHITE);
            badge.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11f);
            badge.setTypeface(AndroidUtilities.bold());
            badge.setGravity(Gravity.CENTER);
            badge.setBackground(Theme.createRoundRectDrawable(AndroidUtilities.dp(10), accent));
            head.addView(badge, LayoutHelper.createLinear(42, 42, 0, 0, 12, 0));

            LinearLayout titleCol = new LinearLayout(activity);
            titleCol.setOrientation(LinearLayout.VERTICAL);
            TextView tvTitle = new TextView(activity);
            tvTitle.setText(title);
            tvTitle.setTextColor(textPrimary);
            tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f);
            tvTitle.setTypeface(AndroidUtilities.bold());
            tvTitle.setMaxLines(2);
            tvTitle.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            titleCol.addView(tvTitle);

            String sizeMb = String.format(Locale.US, "%.2f MB", f.length() / (1024f * 1024f));
            TextView tvMeta = new TextView(activity);
            tvMeta.setText(lastPage > 0 ? (sizeMb + " · Resume page " + (lastPage + 1)) : (sizeMb + " · Choose how to open"));
            tvMeta.setTextColor(textMuted);
            tvMeta.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f);
            titleCol.addView(tvMeta, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));
            head.addView(titleCol, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));
            root.addView(head);

            AlertDialog[] holder = new AlertDialog[1];

            // Option 1: Floating In-App Reader (highlighted native card)
            LinearLayout optInApp = makeChooserCard(
                    activity,
                    Theme.multAlpha(accent, 0.12f),
                    accent,
                    R.drawable.msg_openin,
                    accent,
                    "Floating Reader (In-App)",
                    lastPage > 0
                            ? "Resume page " + (lastPage + 1) + " · Movable window over chats"
                            : "Phone-sized window with Sepia, Night & Bookmarks",
                    textPrimary,
                    textMuted
            );
            optInApp.setOnClickListener(v -> {
                if (holder[0] != null) holder[0].dismiss();
                openFloatingPdf(activity, f, title, openExternalAction);
            });
            root.addView(optInApp, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));

            // Option 2: External App (clean soft card)
            LinearLayout optExt = makeChooserCard(
                    activity,
                    bgCard,
                    Theme.getColor(Theme.key_divider),
                    R.drawable.msg_share,
                    textMuted,
                    "External PDF App",
                    "Open in Adobe, Drive or system viewer",
                    textPrimary,
                    textMuted
            );
            optExt.setOnClickListener(v -> {
                if (holder[0] != null) holder[0].dismiss();
                bypassChooserOnce = true;
                try {
                    openExternalAction.run();
                } finally {
                    bypassChooserOnce = false;
                }
            });
            root.addView(optExt, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

            AlertDialog.Builder builder = new AlertDialog.Builder(activity);
            builder.setView(root);
            builder.setNegativeButton("Cancel", null);
            AlertDialog dlg = builder.create();
            holder[0] = dlg;
            dlg.show();
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static LinearLayout makeChooserCard(
            Context ctx, int bgColor, int strokeColor, int iconRes, int iconTint,
            String title, String subtitle, int titleColor, int subColor) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(AndroidUtilities.dp(14), AndroidUtilities.dp(13), AndroidUtilities.dp(14), AndroidUtilities.dp(13));
        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadius(AndroidUtilities.dp(14));
        gd.setColor(bgColor);
        gd.setStroke(AndroidUtilities.dp(1), strokeColor);
        card.setBackground(gd);

        ImageView icon = new ImageView(ctx);
        icon.setImageResource(iconRes);
        icon.setColorFilter(iconTint);
        icon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        card.addView(icon, LayoutHelper.createLinear(28, 28, 0, 0, 12, 0));

        LinearLayout textCol = new LinearLayout(ctx);
        textCol.setOrientation(LinearLayout.VERTICAL);
        TextView tvT = new TextView(ctx);
        tvT.setText(title);
        tvT.setTextColor(titleColor);
        tvT.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14.5f);
        tvT.setTypeface(AndroidUtilities.bold());
        textCol.addView(tvT);

        TextView tvS = new TextView(ctx);
        tvS.setText(subtitle);
        tvS.setTextColor(subColor);
        tvS.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f);
        textCol.addView(tvS, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));
        card.addView(textCol, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));
        return card;
    }

    public static void closeFloating() {
        if (activeOverlay != null) {
            try {
                if (activeOverlay.getParent() instanceof ViewGroup) {
                    ((ViewGroup) activeOverlay.getParent()).removeView(activeOverlay);
                }
            } catch (Throwable ignored) {
            }
            activeOverlay = null;
        }
        if (activeMiniPill != null) {
            try {
                if (activeMiniPill.getParent() instanceof ViewGroup) {
                    ((ViewGroup) activeMiniPill.getParent()).removeView(activeMiniPill);
                }
            } catch (Throwable ignored) {
            }
            activeMiniPill = null;
        }
        try {
            if (activeRenderer != null) {
                activeRenderer.close();
                activeRenderer = null;
            }
        } catch (Throwable ignored) {
        }
        try {
            if (activePfd != null) {
                activePfd.close();
                activePfd = null;
            }
        } catch (Throwable ignored) {
        }
        if (activeBitmap != null && !activeBitmap.isRecycled()) {
            activeBitmap.recycle();
        }
        activeBitmap = null;
    }

    public static void openFloatingPdf(Activity activity, File file, String title, Runnable openExternalAction) {
        closeFloating();
        try {
            ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
            ParcelFileDescriptor pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
            PdfRenderer renderer = new PdfRenderer(pfd);
            if (renderer.getPageCount() <= 0) {
                renderer.close();
                pfd.close();
                Toast.makeText(activity, "PDF has no pages", Toast.LENGTH_SHORT).show();
                return;
            }
            activePfd = pfd;
            activeRenderer = renderer;

            final SharedPreferences prefs = getPrefs(activity);
            final String key = pdfKey(file, title);
            final int pageCount = renderer.getPageCount();
            final int savedLast = prefs.getInt("last_" + key, 0);
            final int[] currentPage = {Math.max(0, Math.min(pageCount - 1, savedLast))};
            final float[] zoom = {1.0f};
            final int[] readMode = {prefs.getInt("read_mode", 0)}; // 0 = Day, 1 = Sepia, 2 = Night
            final int[] sizeMode = {0}; // 0 = Phone, 1 = Compact, 2 = Max

            // Load bookmarked pages
            final Set<Integer> bookmarks = new LinkedHashSet<>();
            String rawBm = prefs.getString("bm_" + key, "");
            if (rawBm != null && !rawBm.isEmpty()) {
                for (String p : rawBm.split(",")) {
                    try {
                        bookmarks.add(Integer.parseInt(p.trim()));
                    } catch (Throwable ignored) {
                    }
                }
            }

            // Native Telegram theme palette
            final int surfColor = Theme.getColor(Theme.key_windowBackgroundWhite);
            final int barColor = Theme.getColor(Theme.key_actionBarDefault);
            final int barText = Theme.getColor(Theme.key_actionBarDefaultTitle);
            final int barIcon = Theme.getColor(Theme.key_actionBarDefaultIcon);
            final int dividerColor = Theme.getColor(Theme.key_divider);
            final int primaryText = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText);
            final int mutedText = Theme.getColor(Theme.key_windowBackgroundWhiteGrayText);
            final int accent = Theme.getColor(Theme.key_featuredStickers_addButton);

            // Outer floating card matching native Telegram sheets
            LinearLayout card = new LinearLayout(activity);
            card.setOrientation(LinearLayout.VERTICAL);
            GradientDrawable cardBg = new GradientDrawable();
            cardBg.setCornerRadius(AndroidUtilities.dp(20));
            cardBg.setColor(surfColor);
            cardBg.setStroke(AndroidUtilities.dp(1), dividerColor);
            card.setBackground(cardBg);
            card.setElevation(AndroidUtilities.dp(22));
            card.setClipToOutline(true);

            // Sleek native-themed Header bar (drag handle + bookmark + minimize + resize + external + close)
            LinearLayout header = new LinearLayout(activity);
            header.setOrientation(LinearLayout.HORIZONTAL);
            header.setGravity(Gravity.CENTER_VERTICAL);
            header.setBackgroundColor(barColor);
            header.setPadding(AndroidUtilities.dp(12), AndroidUtilities.dp(6), AndroidUtilities.dp(6), AndroidUtilities.dp(6));

            TextView dragDot = new TextView(activity);
            dragDot.setText("⋮⋮");
            dragDot.setTextColor(Theme.multAlpha(barIcon, 0.65f));
            dragDot.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f);
            dragDot.setPadding(0, 0, AndroidUtilities.dp(6), 0);
            header.addView(dragDot);

            TextView titleView = new TextView(activity);
            titleView.setText(title);
            titleView.setTextColor(barText);
            titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f);
            titleView.setTypeface(AndroidUtilities.bold());
            titleView.setSingleLine(true);
            titleView.setEllipsize(TextUtils.TruncateAt.END);
            header.addView(titleView, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 0, 0, 4, 0));

            TextView bmBtn = makeHeaderBtn(activity, "☆", barIcon);
            TextView minBtn = makeHeaderBtn(activity, "—", barIcon);
            TextView sizeBtn = makeHeaderBtn(activity, "⤢", barIcon);
            TextView extBtn = makeHeaderBtn(activity, "↗", barIcon);
            TextView closeBtn = makeHeaderBtn(activity, "✕", barIcon);
            header.addView(bmBtn);
            header.addView(minBtn);
            header.addView(sizeBtn);
            header.addView(extBtn);
            header.addView(closeBtn);
            card.addView(header, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 42));

            View topDiv = new View(activity);
            topDiv.setBackgroundColor(dividerColor);
            card.addView(topDiv, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 1));

            // PDF render viewport wrapped in FrameLayout to support draggable Reading Ruler
            FrameLayout viewportFrame = new FrameLayout(activity);
            ScrollView vScroll = new ScrollView(activity);
            vScroll.setBackgroundColor(0xFFECEFF4);
            HorizontalScrollView hScroll = new HorizontalScrollView(activity);
            hScroll.setFillViewport(true);
            ImageView pageImg = new ImageView(activity);
            pageImg.setAdjustViewBounds(true);
            pageImg.setScaleType(ImageView.ScaleType.FIT_CENTER);
            pageImg.setBackgroundColor(Color.WHITE);
            hScroll.addView(pageImg, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            vScroll.addView(hScroll, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            viewportFrame.addView(vScroll, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            // Draggable translucent Reading Ruler strip (guides eye movement & reduces line re-reading)
            final View readingRuler = new View(activity);
            GradientDrawable rulerBg = new GradientDrawable();
            rulerBg.setColor(0x28F59E0B);
            rulerBg.setStroke(AndroidUtilities.dp(1), 0x88D97706);
            readingRuler.setBackground(rulerBg);
            final FrameLayout.LayoutParams rulerLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, AndroidUtilities.dp(34));
            rulerLp.gravity = Gravity.TOP;
            rulerLp.topMargin = AndroidUtilities.dp(110);
            readingRuler.setVisibility(QuizGramFocusVisuals.isReadingRuler(activity) ? View.VISIBLE : View.GONE);
            final float[] rulerDownY = {0f};
            final int[] rulerStartTop = {0};
            readingRuler.setOnTouchListener((v, e) -> {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        rulerDownY[0] = e.getRawY();
                        rulerStartTop[0] = rulerLp.topMargin;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        int maxTop = Math.max(0, viewportFrame.getHeight() - rulerLp.height);
                        int nt = Math.max(0, Math.min(maxTop, rulerStartTop[0] + Math.round(e.getRawY() - rulerDownY[0])));
                        rulerLp.topMargin = nt;
                        readingRuler.setLayoutParams(rulerLp);
                        return true;
                    default:
                        return false;
                }
            });
            viewportFrame.addView(readingRuler, rulerLp);
            card.addView(viewportFrame, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 0, 1f));

            View botDiv = new View(activity);
            botDiv.setBackgroundColor(dividerColor);
            card.addView(botDiv, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 1));

            // Compact SeekBar scrubber for instant navigation across long PDFs
            SeekBar seekBar = new SeekBar(activity);
            seekBar.setMax(Math.max(1, pageCount - 1));
            seekBar.setProgress(currentPage[0]);
            seekBar.setPadding(AndroidUtilities.dp(14), AndroidUtilities.dp(6), AndroidUtilities.dp(14), AndroidUtilities.dp(2));
            seekBar.setBackgroundColor(surfColor);
            seekBar.setVisibility(pageCount > 1 ? View.VISIBLE : View.GONE);
            card.addView(seekBar, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

            // Sleek bottom controls bar
            LinearLayout footer = new LinearLayout(activity);
            footer.setOrientation(LinearLayout.HORIZONTAL);
            footer.setGravity(Gravity.CENTER_VERTICAL);
            footer.setBackgroundColor(surfColor);
            footer.setPadding(AndroidUtilities.dp(8), AndroidUtilities.dp(4), AndroidUtilities.dp(8), AndroidUtilities.dp(6));

            TextView prevBtn = makePillBtn(activity, "‹", primaryText, Theme.multAlpha(mutedText, 0.14f));
            TextView pageLabel = makePillBtn(activity, (currentPage[0] + 1) + " / " + pageCount, accent, Theme.multAlpha(accent, 0.12f));
            TextView nextBtn = makePillBtn(activity, "›", primaryText, Theme.multAlpha(mutedText, 0.14f));
            TextView rulerBtn = makePillBtn(activity, "Ruler",
                    QuizGramFocusVisuals.isReadingRuler(activity) ? 0xFFB45309 : primaryText,
                    QuizGramFocusVisuals.isReadingRuler(activity) ? 0x26F59E0B : Theme.multAlpha(mutedText, 0.14f));
            TextView zoomBtn = makePillBtn(activity, "1.0×", primaryText, Theme.multAlpha(mutedText, 0.14f));
            TextView modeBtn = makePillBtn(activity, "Day", primaryText, Theme.multAlpha(mutedText, 0.14f));

            rulerBtn.setOnClickListener(v -> {
                boolean next = !QuizGramFocusVisuals.isReadingRuler(activity);
                QuizGramFocusVisuals.setReadingRuler(activity, next);
                readingRuler.setVisibility(next ? View.VISIBLE : View.GONE);
                rulerBtn.setTextColor(next ? 0xFFB45309 : primaryText);
                rulerBtn.setBackground(Theme.createRoundRectDrawable(AndroidUtilities.dp(10), next ? 0x26F59E0B : Theme.multAlpha(mutedText, 0.14f)));
            });

            footer.addView(prevBtn, LayoutHelper.createLinear(34, 32, 0, 0, 4, 0));
            footer.addView(pageLabel, LayoutHelper.createLinear(0, 32, 1f, 0, 0, 4, 0));
            footer.addView(nextBtn, LayoutHelper.createLinear(34, 32, 0, 0, 4, 0));
            footer.addView(rulerBtn, LayoutHelper.createLinear(48, 32, 0, 0, 4, 0));
            footer.addView(zoomBtn, LayoutHelper.createLinear(44, 32, 0, 0, 4, 0));
            footer.addView(modeBtn, LayoutHelper.createLinear(50, 32));
            card.addView(footer, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 42));

            // Default phone-sized window on tablet
            int defaultW = Math.min(AndroidUtilities.dp(360), decor.getWidth() - AndroidUtilities.dp(24));
            int defaultH = Math.min(AndroidUtilities.dp(580), decor.getHeight() - AndroidUtilities.dp(80));
            if (defaultW <= 0) defaultW = AndroidUtilities.dp(340);
            if (defaultH <= 0) defaultH = AndroidUtilities.dp(520);

            FrameLayout.LayoutParams cardLp = new FrameLayout.LayoutParams(defaultW, defaultH);
            cardLp.gravity = Gravity.TOP | Gravity.START;
            cardLp.leftMargin = Math.max(AndroidUtilities.dp(12), (decor.getWidth() - defaultW) / 2);
            cardLp.topMargin = Math.max(AndroidUtilities.dp(56), (decor.getHeight() - defaultH) / 3);

            Runnable saveBookmarks = () -> {
                StringBuilder sb = new StringBuilder();
                for (Integer idx : bookmarks) {
                    if (sb.length() > 0) sb.append(',');
                    sb.append(idx);
                }
                prefs.edit().putString("bm_" + key, sb.toString()).apply();
            };

            Runnable updateBmIcon = () -> {
                boolean isBm = bookmarks.contains(currentPage[0]);
                bmBtn.setText(isBm ? "★" : "☆");
                bmBtn.setTextColor(isBm ? 0xFFF59E0B : barIcon);
            };

            Runnable renderCurrent = () -> {
                final int pIdx = currentPage[0];
                final float z = zoom[0];
                prefs.edit().putInt("last_" + key, pIdx).apply();
                pageLabel.setText((pIdx + 1) + " / " + pageCount + (bookmarks.contains(pIdx) ? " ★" : ""));
                zoomBtn.setText(String.format(Locale.US, "%.1f×", z));
                if (seekBar.getProgress() != pIdx) seekBar.setProgress(pIdx);
                updateBmIcon.run();
                renderExecutor.execute(() -> {
                    PdfRenderer r = activeRenderer;
                    if (r == null) return;
                    try {
                        synchronized (QuizGramPdfViewer.class) {
                            if (activeRenderer == null) return;
                            PdfRenderer.Page page = activeRenderer.openPage(pIdx);
                            int baseW = Math.max(640, Math.round(AndroidUtilities.dp(350) * 2.0f * z));
                            int w = Math.min(baseW, 2100);
                            int h = Math.max(1, Math.round((float) page.getHeight() * w / page.getWidth()));
                            Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                            bmp.eraseColor(Color.WHITE);
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                            page.close();
                            final Bitmap old = activeBitmap;
                            activeBitmap = bmp;
                            AndroidUtilities.runOnUIThread(() -> {
                                pageImg.setImageBitmap(bmp);
                                ViewGroup.LayoutParams imgLp = pageImg.getLayoutParams();
                                imgLp.width = z > 1.05f ? Math.round(card.getWidth() * z) : ViewGroup.LayoutParams.MATCH_PARENT;
                                pageImg.setLayoutParams(imgLp);
                                if (old != null && !old.isRecycled() && old != bmp) {
                                    old.recycle();
                                }
                            });
                        }
                    } catch (Throwable ignored) {
                    }
                });
            };

            Runnable applyReadMode = () -> {
                prefs.edit().putInt("read_mode", readMode[0]).apply();
                if (readMode[0] == 0) {
                    pageImg.setColorFilter(null);
                    vScroll.setBackgroundColor(0xFFECEFF4);
                    modeBtn.setText("Day");
                } else if (readMode[0] == 1) {
                    ColorMatrix cm = new ColorMatrix(new float[]{
                            0.95f, 0f, 0f, 0f, 10f,
                            0f, 0.88f, 0f, 0f, 4f,
                            0f, 0f, 0.72f, 0f, -10f,
                            0f, 0f, 0f, 1f, 0f
                    });
                    pageImg.setColorFilter(new ColorMatrixColorFilter(cm));
                    vScroll.setBackgroundColor(0xFFE7DFCF);
                    modeBtn.setText("Sepia");
                } else {
                    ColorMatrix cm = new ColorMatrix(new float[]{
                            -1f, 0f, 0f, 0f, 255f,
                            0f, -1f, 0f, 0f, 255f,
                            0f, 0f, -1f, 0f, 255f,
                            0f, 0f, 0f, 1f, 0f
                    });
                    pageImg.setColorFilter(new ColorMatrixColorFilter(cm));
                    vScroll.setBackgroundColor(0xFF0F172A);
                    modeBtn.setText("Night");
                }
            };

            makeDraggable(header, card, cardLp);

            // Double-tap page to toggle quick zoom (1.0x <-> 1.6x)
            final long[] lastTapMs = {0};
            pageImg.setOnClickListener(v -> {
                long now = System.currentTimeMillis();
                if (now - lastTapMs[0] < 320) {
                    zoom[0] = zoom[0] > 1.2f ? 1.0f : 1.6f;
                    renderCurrent.run();
                    lastTapMs[0] = 0;
                } else {
                    lastTapMs[0] = now;
                }
            });

            // Minimized native pill
            TextView miniPill = new TextView(activity);
            miniPill.setText("PDF · " + (currentPage[0] + 1) + "/" + pageCount);
            miniPill.setTextColor(Color.WHITE);
            miniPill.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f);
            miniPill.setTypeface(AndroidUtilities.bold());
            miniPill.setPadding(AndroidUtilities.dp(14), AndroidUtilities.dp(8), AndroidUtilities.dp(14), AndroidUtilities.dp(8));
            miniPill.setBackground(Theme.createRoundRectDrawable(AndroidUtilities.dp(20), accent));
            miniPill.setElevation(AndroidUtilities.dp(14));
            miniPill.setVisibility(View.GONE);
            FrameLayout.LayoutParams miniLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            miniLp.gravity = Gravity.TOP | Gravity.END;
            miniLp.topMargin = AndroidUtilities.dp(110);
            miniLp.rightMargin = AndroidUtilities.dp(12);
            miniPill.setOnClickListener(v -> {
                miniPill.setVisibility(View.GONE);
                card.setVisibility(View.VISIBLE);
            });
            decor.addView(miniPill, miniLp);
            activeMiniPill = miniPill;

            bmBtn.setOnClickListener(v -> {
                if (bookmarks.contains(currentPage[0])) {
                    bookmarks.remove(currentPage[0]);
                    Toast.makeText(activity, "Bookmark removed", Toast.LENGTH_SHORT).show();
                } else {
                    bookmarks.add(currentPage[0]);
                    Toast.makeText(activity, "Page " + (currentPage[0] + 1) + " bookmarked ★", Toast.LENGTH_SHORT).show();
                }
                saveBookmarks.run();
                updateBmIcon.run();
                pageLabel.setText((currentPage[0] + 1) + " / " + pageCount + (bookmarks.contains(currentPage[0]) ? " ★" : ""));
            });
            minBtn.setOnClickListener(v -> {
                miniPill.setText("PDF · " + (currentPage[0] + 1) + "/" + pageCount);
                card.setVisibility(View.GONE);
                miniPill.setVisibility(View.VISIBLE);
            });
            sizeBtn.setOnClickListener(v -> {
                sizeMode[0] = (sizeMode[0] + 1) % 3;
                if (sizeMode[0] == 0) {
                    cardLp.width = Math.min(AndroidUtilities.dp(360), decor.getWidth() - AndroidUtilities.dp(24));
                    cardLp.height = Math.min(AndroidUtilities.dp(580), decor.getHeight() - AndroidUtilities.dp(80));
                } else if (sizeMode[0] == 1) {
                    cardLp.width = Math.min(AndroidUtilities.dp(290), decor.getWidth() - AndroidUtilities.dp(24));
                    cardLp.height = Math.min(AndroidUtilities.dp(430), decor.getHeight() - AndroidUtilities.dp(100));
                } else {
                    cardLp.width = decor.getWidth() - AndroidUtilities.dp(16);
                    cardLp.height = decor.getHeight() - AndroidUtilities.dp(60);
                    cardLp.leftMargin = AndroidUtilities.dp(8);
                    cardLp.topMargin = AndroidUtilities.dp(36);
                }
                card.setLayoutParams(cardLp);
                renderCurrent.run();
            });
            extBtn.setOnClickListener(v -> {
                bypassChooserOnce = true;
                try {
                    if (openExternalAction != null) openExternalAction.run();
                } finally {
                    bypassChooserOnce = false;
                }
            });
            closeBtn.setOnClickListener(v -> closeFloating());

            seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                    if (fromUser) pageLabel.setText((progress + 1) + " / " + pageCount);
                }
                @Override public void onStartTrackingTouch(SeekBar sb) {}
                @Override
                public void onStopTrackingTouch(SeekBar sb) {
                    currentPage[0] = sb.getProgress();
                    vScroll.scrollTo(0, 0);
                    renderCurrent.run();
                }
            });

            prevBtn.setOnClickListener(v -> {
                if (currentPage[0] > 0) {
                    currentPage[0]--;
                    vScroll.scrollTo(0, 0);
                    renderCurrent.run();
                }
            });
            nextBtn.setOnClickListener(v -> {
                if (currentPage[0] < pageCount - 1) {
                    currentPage[0]++;
                    vScroll.scrollTo(0, 0);
                    renderCurrent.run();
                }
            });
            pageLabel.setOnClickListener(v -> {
                EditText input = new EditText(activity);
                input.setInputType(InputType.TYPE_CLASS_NUMBER);
                input.setHint("1 - " + pageCount);
                input.setText(String.valueOf(currentPage[0] + 1));
                AlertDialog.Builder jb = new AlertDialog.Builder(activity)
                        .setTitle("Jump to Page")
                        .setView(input)
                        .setPositiveButton("Go", (d, w) -> {
                            try {
                                int n = Integer.parseInt(input.getText().toString().trim());
                                if (n >= 1 && n <= pageCount) {
                                    currentPage[0] = n - 1;
                                    vScroll.scrollTo(0, 0);
                                    renderCurrent.run();
                                }
                            } catch (Throwable ignored) {
                            }
                        })
                        .setNegativeButton("Cancel", null);
                if (!bookmarks.isEmpty()) {
                    jb.setNeutralButton("Bookmarks (" + bookmarks.size() + ")", (d, w) -> {
                        Integer[] arr = bookmarks.toArray(new Integer[0]);
                        CharSequence[] lbls = new CharSequence[arr.length];
                        for (int i = 0; i < arr.length; i++) lbls[i] = "★ Page " + (arr[i] + 1);
                        new AlertDialog.Builder(activity)
                                .setTitle("Bookmarked Pages")
                                .setItems(lbls, (d2, which) -> {
                                    currentPage[0] = arr[which];
                                    vScroll.scrollTo(0, 0);
                                    renderCurrent.run();
                                })
                                .setNegativeButton("Close", null)
                                .show();
                    });
                }
                jb.show();
            });
            zoomBtn.setOnClickListener(v -> {
                if (zoom[0] < 1.2f) zoom[0] = 1.5f;
                else if (zoom[0] < 1.8f) zoom[0] = 2.0f;
                else zoom[0] = 1.0f;
                renderCurrent.run();
            });
            modeBtn.setOnClickListener(v -> {
                readMode[0] = (readMode[0] + 1) % 3;
                applyReadMode.run();
            });

            decor.addView(card, cardLp);
            activeOverlay = card;
            applyReadMode.run();
            renderCurrent.run();
        } catch (Throwable t) {
            closeFloating();
            Toast.makeText(activity, "PDF viewer error: " + t.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private static void makeDraggable(View handle, View target, FrameLayout.LayoutParams lp) {
        final float[] downX = {0}, downY = {0};
        final int[] startL = {0}, startT = {0};
        handle.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX[0] = e.getRawX();
                    downY[0] = e.getRawY();
                    startL[0] = lp.leftMargin;
                    startT[0] = lp.topMargin;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    int nx = startL[0] + Math.round(e.getRawX() - downX[0]);
                    int ny = startT[0] + Math.round(e.getRawY() - downY[0]);
                    ViewGroup parent = (ViewGroup) target.getParent();
                    if (parent != null) {
                        nx = Math.max(0, Math.min(parent.getWidth() - target.getWidth() / 3, nx));
                        ny = Math.max(AndroidUtilities.dp(24), Math.min(parent.getHeight() - AndroidUtilities.dp(50), ny));
                    }
                    lp.leftMargin = nx;
                    lp.topMargin = ny;
                    target.setLayoutParams(lp);
                    return true;
                default:
                    return false;
            }
        });
    }

    private static TextView makeHeaderBtn(Context ctx, String text, int color) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(color);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f);
        tv.setTypeface(AndroidUtilities.bold());
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(AndroidUtilities.dp(7), AndroidUtilities.dp(4), AndroidUtilities.dp(7), AndroidUtilities.dp(4));
        return tv;
    }

    private static TextView makePillBtn(Context ctx, String text, int fg, int bg) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(fg);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f);
        tv.setTypeface(AndroidUtilities.bold());
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(Theme.createRoundRectDrawable(AndroidUtilities.dp(10), bg));
        return tv;
    }
}
