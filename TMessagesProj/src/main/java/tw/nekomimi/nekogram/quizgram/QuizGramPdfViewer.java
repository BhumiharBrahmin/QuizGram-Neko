package tw.nekomimi.nekogram.quizgram;

import android.app.Activity;
import android.content.Context;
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
import android.widget.TextView;
import android.widget.Toast;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

import java.io.File;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Floating Picture-in-Picture (PiP) In-App PDF Viewer for QuizGram-Neko.
 * Created for Keshav Singh — uses native Android PdfRenderer (zero extra APK bloat).
 * Opens as a draggable phone-sized window on tablets so live quizzes & chats stay usable behind it.
 */
public final class QuizGramPdfViewer {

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

    public static boolean isPdf(File f, String fileName, String mimeType) {
        if ("application/pdf".equalsIgnoreCase(mimeType)) return true;
        if (fileName != null && fileName.toLowerCase(Locale.ROOT).endsWith(".pdf")) return true;
        return f != null && f.getName().toLowerCase(Locale.ROOT).endsWith(".pdf");
    }

    /**
     * Shows chooser: Open in QuizGram Floating PDF Viewer OR External App.
     * Returns true if handled by chooser.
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
            CharSequence[] options = new CharSequence[]{
                    "Open in Floating PDF Viewer (In-App)",
                    "Open in External App"
            };
            AlertDialog.Builder builder = new AlertDialog.Builder(activity);
            builder.setTitle(title);
            builder.setItems(options, (d, which) -> {
                if (which == 0) {
                    openFloatingPdf(activity, f, title, openExternalAction);
                } else {
                    bypassChooserOnce = true;
                    try {
                        openExternalAction.run();
                    } finally {
                        bypassChooserOnce = false;
                    }
                }
            });
            builder.setNegativeButton("Cancel", null);
            builder.show();
            return true;
        } catch (Throwable t) {
            return false;
        }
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

            final int pageCount = renderer.getPageCount();
            final int[] currentPage = {0};
            final float[] zoom = {1.0f};
            final int[] readMode = {0}; // 0 = Normal, 1 = Sepia, 2 = Night Invert
            final int[] sizeMode = {0}; // 0 = Phone (360x560dp), 1 = Compact (280x420dp), 2 = Large

            // Outer draggable floating card
            LinearLayout card = new LinearLayout(activity);
            card.setOrientation(LinearLayout.VERTICAL);
            GradientDrawable cardBg = new GradientDrawable();
            cardBg.setCornerRadius(AndroidUtilities.dp(18));
            cardBg.setColor(0xFFFFFFFF);
            cardBg.setStroke(AndroidUtilities.dp(1), 0x33000000);
            card.setBackground(cardBg);
            card.setElevation(AndroidUtilities.dp(18));
            card.setClipToOutline(true);

            // Header bar (drag handle + title + minimize + resize + external + close)
            LinearLayout header = new LinearLayout(activity);
            header.setOrientation(LinearLayout.HORIZONTAL);
            header.setGravity(Gravity.CENTER_VERTICAL);
            header.setBackgroundColor(0xFF102A51);
            header.setPadding(AndroidUtilities.dp(10), AndroidUtilities.dp(6), AndroidUtilities.dp(6), AndroidUtilities.dp(6));

            TextView titleView = new TextView(activity);
            titleView.setText(title);
            titleView.setTextColor(Color.WHITE);
            titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f);
            titleView.setTypeface(AndroidUtilities.bold());
            titleView.setSingleLine(true);
            titleView.setEllipsize(TextUtils.TruncateAt.END);
            header.addView(titleView, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 0, 0, 4, 0));

            TextView minBtn = makeHeaderChip(activity, "—");
            TextView sizeBtn = makeHeaderChip(activity, "⤢");
            TextView extBtn = makeHeaderChip(activity, "↗");
            TextView closeBtn = makeHeaderChip(activity, "✕");
            header.addView(minBtn);
            header.addView(sizeBtn);
            header.addView(extBtn);
            header.addView(closeBtn);
            card.addView(header, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 38));

            // PDF canvas area inside vertical + horizontal scroll views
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
            card.addView(vScroll, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 0, 1f));

            // Bottom toolbar: Prev, Page X/N (tap to jump), Next, Zoom-, Zoom+, Reading Mode
            LinearLayout footer = new LinearLayout(activity);
            footer.setOrientation(LinearLayout.HORIZONTAL);
            footer.setGravity(Gravity.CENTER_VERTICAL);
            footer.setBackgroundColor(0xFFF6F8FC);
            footer.setPadding(AndroidUtilities.dp(6), AndroidUtilities.dp(4), AndroidUtilities.dp(6), AndroidUtilities.dp(4));

            TextView prevBtn = makeFootBtn(activity, "‹");
            TextView pageLabel = makeFootBtn(activity, "1 / " + pageCount);
            TextView nextBtn = makeFootBtn(activity, "›");
            TextView zoomOutBtn = makeFootBtn(activity, "−");
            TextView zoomInBtn = makeFootBtn(activity, "+");
            TextView modeBtn = makeFootBtn(activity, "☀");

            footer.addView(prevBtn, LayoutHelper.createLinear(34, 32));
            footer.addView(pageLabel, LayoutHelper.createLinear(0, 32, 1f));
            footer.addView(nextBtn, LayoutHelper.createLinear(34, 32));
            footer.addView(zoomOutBtn, LayoutHelper.createLinear(32, 32));
            footer.addView(zoomInBtn, LayoutHelper.createLinear(32, 32));
            footer.addView(modeBtn, LayoutHelper.createLinear(34, 32));
            card.addView(footer, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 40));

            // Size params (Phone-sized default on tablet!)
            int defaultW = Math.min(AndroidUtilities.dp(360), decor.getWidth() - AndroidUtilities.dp(24));
            int defaultH = Math.min(AndroidUtilities.dp(560), decor.getHeight() - AndroidUtilities.dp(80));
            if (defaultW <= 0) defaultW = AndroidUtilities.dp(340);
            if (defaultH <= 0) defaultH = AndroidUtilities.dp(520);

            FrameLayout.LayoutParams cardLp = new FrameLayout.LayoutParams(defaultW, defaultH);
            cardLp.gravity = Gravity.TOP | Gravity.START;
            cardLp.leftMargin = Math.max(AndroidUtilities.dp(12), (decor.getWidth() - defaultW) / 2);
            cardLp.topMargin = Math.max(AndroidUtilities.dp(56), (decor.getHeight() - defaultH) / 3);

            // Render helper (async on background thread so quizzes behind NEVER stutter!)
            Runnable renderCurrent = () -> {
                final int pIdx = currentPage[0];
                final float z = zoom[0];
                pageLabel.setText((pIdx + 1) + " / " + pageCount);
                renderExecutor.execute(() -> {
                    PdfRenderer r = activeRenderer;
                    if (r == null) return;
                    try {
                        synchronized (QuizGramPdfViewer.class) {
                            if (activeRenderer == null) return;
                            PdfRenderer.Page page = activeRenderer.openPage(pIdx);
                            int baseW = Math.max(600, Math.round(AndroidUtilities.dp(340) * 2.0f * z));
                            int w = Math.min(baseW, 2000);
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
                if (readMode[0] == 0) {
                    pageImg.setColorFilter(null);
                    vScroll.setBackgroundColor(0xFFECEFF4);
                    modeBtn.setText("☀");
                } else if (readMode[0] == 1) {
                    ColorMatrix cm = new ColorMatrix(new float[]{
                            0.95f, 0f, 0f, 0f, 10f,
                            0f, 0.88f, 0f, 0f, 4f,
                            0f, 0f, 0.72f, 0f, -10f,
                            0f, 0f, 0f, 1f, 0f
                    });
                    pageImg.setColorFilter(new ColorMatrixColorFilter(cm));
                    vScroll.setBackgroundColor(0xFFE7DFCF);
                    modeBtn.setText("◐");
                } else {
                    ColorMatrix cm = new ColorMatrix(new float[]{
                            -1f, 0f, 0f, 0f, 255f,
                            0f, -1f, 0f, 0f, 255f,
                            0f, 0f, -1f, 0f, 255f,
                            0f, 0f, 0f, 1f, 0f
                    });
                    pageImg.setColorFilter(new ColorMatrixColorFilter(cm));
                    vScroll.setBackgroundColor(0xFF111827);
                    modeBtn.setText("☾");
                }
            };

            // Drag header to move anywhere across the tablet/phone screen!
            makeDraggable(header, card, cardLp);

            // Mini floating pill when minimized
            TextView miniPill = new TextView(activity);
            miniPill.setText("📄 PDF");
            miniPill.setTextColor(Color.WHITE);
            miniPill.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f);
            miniPill.setTypeface(AndroidUtilities.bold());
            miniPill.setPadding(AndroidUtilities.dp(12), AndroidUtilities.dp(7), AndroidUtilities.dp(12), AndroidUtilities.dp(7));
            miniPill.setBackground(Theme.createRoundRectDrawable(AndroidUtilities.dp(18), 0xEE102A51));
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

            minBtn.setOnClickListener(v -> {
                card.setVisibility(View.GONE);
                miniPill.setVisibility(View.VISIBLE);
            });
            sizeBtn.setOnClickListener(v -> {
                sizeMode[0] = (sizeMode[0] + 1) % 3;
                if (sizeMode[0] == 0) {
                    cardLp.width = Math.min(AndroidUtilities.dp(360), decor.getWidth() - AndroidUtilities.dp(24));
                    cardLp.height = Math.min(AndroidUtilities.dp(560), decor.getHeight() - AndroidUtilities.dp(80));
                } else if (sizeMode[0] == 1) {
                    cardLp.width = Math.min(AndroidUtilities.dp(280), decor.getWidth() - AndroidUtilities.dp(24));
                    cardLp.height = Math.min(AndroidUtilities.dp(420), decor.getHeight() - AndroidUtilities.dp(100));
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
                new AlertDialog.Builder(activity)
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
                        .setNegativeButton("Cancel", null)
                        .show();
            });
            zoomInBtn.setOnClickListener(v -> {
                zoom[0] = Math.min(2.4f, zoom[0] + 0.3f);
                renderCurrent.run();
            });
            zoomOutBtn.setOnClickListener(v -> {
                zoom[0] = Math.max(1.0f, zoom[0] - 0.3f);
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

    private static TextView makeHeaderChip(Context ctx, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f);
        tv.setTypeface(AndroidUtilities.bold());
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(AndroidUtilities.dp(7), AndroidUtilities.dp(4), AndroidUtilities.dp(7), AndroidUtilities.dp(4));
        return tv;
    }

    private static TextView makeFootBtn(Context ctx, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(0xFF102A51);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f);
        tv.setTypeface(AndroidUtilities.bold());
        tv.setGravity(Gravity.CENTER);
        return tv;
    }
}
