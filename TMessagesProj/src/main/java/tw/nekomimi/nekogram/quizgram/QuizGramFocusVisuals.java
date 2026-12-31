package tw.nekomimi.nekogram.quizgram;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;

import java.lang.ref.WeakReference;

/**
 * Lightweight, toggleable Visual Focus & Quiz Performance helper for QuizGram-Neko.
 * Zero extra threads, zero polling loops, volatile RAM caches (zero hot-path I/O).
 * - Grayscale Study Mode (GPU hardware ColorMatrix, instant across all screens)
 * - Warm Eye-Comfort Tint (non-touchable amber overlay for night reading)
 * - Reading Ruler flag (used by QuizGramPdfViewer)
 * - Quiz Tunnel Mode flag (reduces peripheral clutter during polls)
 * - Live Quiz Boost (keeps screen awake + defers background cache I/O)
 * - 2px Focus Progress Line (Zeigarnik Effect bar while Focus Timer runs)
 */
public final class QuizGramFocusVisuals {

    private static final String PREFS = "quizgram_focus_visuals";
    private static final String KEY_GRAYSCALE = "grayscale_mode";
    private static final String KEY_WARM_TINT = "warm_tint";
    private static final String KEY_READING_RULER = "reading_ruler";
    private static final String KEY_QUIZ_TUNNEL = "quiz_tunnel";
    private static final String KEY_QUIZ_BOOST = "quiz_boost";

    private static final String TAG_WARM_OVERLAY = "qg_warm_overlay";
    private static final String TAG_FOCUS_LINE = "qg_focus_line";

    private static volatile boolean loaded = false;
    private static volatile boolean grayscaleCached = false;
    private static volatile boolean warmTintCached = false;
    private static volatile boolean readingRulerCached = false;
    private static volatile boolean quizTunnelCached = false;
    private static volatile boolean quizBoostCached = true;

    private static Paint grayscalePaint;
    private static WeakReference<Activity> lastActivityRef;
    private static boolean listenerRegistered = false;

    private QuizGramFocusVisuals() {
    }

    private static SharedPreferences getPrefs(Context ctx) {
        Context c = ctx != null ? ctx : ApplicationLoader.applicationContext;
        return c != null ? c.getSharedPreferences(PREFS, Context.MODE_PRIVATE) : null;
    }

    private static void ensureLoaded(Context ctx) {
        if (loaded) return;
        SharedPreferences p = getPrefs(ctx);
        if (p != null) {
            grayscaleCached = p.getBoolean(KEY_GRAYSCALE, false);
            warmTintCached = p.getBoolean(KEY_WARM_TINT, false);
            readingRulerCached = p.getBoolean(KEY_READING_RULER, false);
            quizTunnelCached = p.getBoolean(KEY_QUIZ_TUNNEL, false);
            quizBoostCached = p.getBoolean(KEY_QUIZ_BOOST, true);
            loaded = true;
        }
    }

    public static boolean isGrayscaleMode(Context ctx) {
        ensureLoaded(ctx);
        return grayscaleCached;
    }

    public static void setGrayscaleMode(Activity activity, boolean on) {
        grayscaleCached = on;
        loaded = true;
        SharedPreferences p = getPrefs(activity);
        if (p != null) p.edit().putBoolean(KEY_GRAYSCALE, on).apply();
        applyToActivity(activity);
    }

    public static boolean isWarmTint(Context ctx) {
        ensureLoaded(ctx);
        return warmTintCached;
    }

    public static void setWarmTint(Activity activity, boolean on) {
        warmTintCached = on;
        loaded = true;
        SharedPreferences p = getPrefs(activity);
        if (p != null) p.edit().putBoolean(KEY_WARM_TINT, on).apply();
        applyToActivity(activity);
    }

    public static boolean isReadingRuler(Context ctx) {
        ensureLoaded(ctx);
        return readingRulerCached;
    }

    public static void setReadingRuler(Context ctx, boolean on) {
        readingRulerCached = on;
        loaded = true;
        SharedPreferences p = getPrefs(ctx);
        if (p != null) p.edit().putBoolean(KEY_READING_RULER, on).apply();
    }

    public static boolean isQuizTunnelMode(Context ctx) {
        ensureLoaded(ctx);
        return quizTunnelCached;
    }

    public static void setQuizTunnelMode(Context ctx, boolean on) {
        quizTunnelCached = on;
        loaded = true;
        SharedPreferences p = getPrefs(ctx);
        if (p != null) p.edit().putBoolean(KEY_QUIZ_TUNNEL, on).apply();
    }

    public static boolean isQuizBoost(Context ctx) {
        ensureLoaded(ctx);
        return quizBoostCached;
    }

    public static void setQuizBoost(Activity activity, boolean on) {
        quizBoostCached = on;
        loaded = true;
        SharedPreferences p = getPrefs(activity);
        if (p != null) p.edit().putBoolean(KEY_QUIZ_BOOST, on).apply();
        applyToActivity(activity);
    }

    private static Paint getGrayscalePaint() {
        if (grayscalePaint == null) {
            ColorMatrix cm = new ColorMatrix();
            cm.setSaturation(0f);
            Paint paint = new Paint();
            paint.setColorFilter(new ColorMatrixColorFilter(cm));
            grayscalePaint = paint;
        }
        return grayscalePaint;
    }

    public static void applyToActivity(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        ensureLoaded(activity);
        lastActivityRef = new WeakReference<>(activity);
        registerTimerListenerOnce();
        try {
            Window window = activity.getWindow();
            if (window == null) return;
            View decor = window.getDecorView();
            if (!(decor instanceof ViewGroup)) return;
            ViewGroup decorGroup = (ViewGroup) decor;

            // 1. Live Quiz Boost: keep screen awake while active
            if (quizBoostCached) {
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            }

            // 2. Grayscale Study Mode (GPU hardware ColorMatrix — instant, zero CPU loop)
            if (grayscaleCached) {
                decor.setLayerType(View.LAYER_TYPE_HARDWARE, getGrayscalePaint());
            } else if (decor.getLayerType() == View.LAYER_TYPE_HARDWARE) {
                decor.setLayerType(View.LAYER_TYPE_NONE, null);
            }

            // 3. Warm Eye-Comfort Tint (non-touchable overlay — never blocks clicks)
            View warm = decorGroup.findViewWithTag(TAG_WARM_OVERLAY);
            if (warmTintCached) {
                if (warm == null) {
                    warm = new View(activity);
                    warm.setTag(TAG_WARM_OVERLAY);
                    warm.setBackgroundColor(0x20FF9E44);
                    warm.setClickable(false);
                    warm.setFocusable(false);
                    warm.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                    FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                    );
                    decorGroup.addView(warm, lp);
                } else {
                    warm.setVisibility(View.VISIBLE);
                    warm.bringToFront();
                }
            } else if (warm != null) {
                warm.setVisibility(View.GONE);
            }

            // 4. 2px Focus Progress Line (Zeigarnik Effect)
            updateFocusLine(decorGroup);
        } catch (Throwable ignored) {
        }
    }

    private static void registerTimerListenerOnce() {
        if (listenerRegistered) return;
        listenerRegistered = true;
        QuizGramStudyHub.addTimerListener(() -> {
            Activity act = lastActivityRef != null ? lastActivityRef.get() : null;
            if (act == null || act.isFinishing() || act.isDestroyed()) return;
            try {
                View decor = act.getWindow() != null ? act.getWindow().getDecorView() : null;
                if (decor instanceof ViewGroup) {
                    updateFocusLine((ViewGroup) decor);
                }
            } catch (Throwable ignored) {
            }
        });
    }

    private static void updateFocusLine(ViewGroup decorGroup) {
        View line = decorGroup.findViewWithTag(TAG_FOCUS_LINE);
        if (!QuizGramStudyHub.isTimerRunning()) {
            if (line != null) line.setVisibility(View.GONE);
            return;
        }
        float frac = QuizGramStudyHub.getTimerProgressFraction();
        if (line == null) {
            line = new View(decorGroup.getContext());
            line.setTag(TAG_FOCUS_LINE);
            line.setBackgroundColor(0xFF10B981);
            line.setClickable(false);
            line.setFocusable(false);
            line.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    Math.max(1, Math.round(decorGroup.getWidth() * frac)),
                    AndroidUtilities.dp(2)
            );
            lp.gravity = Gravity.TOP | Gravity.START;
            decorGroup.addView(line, lp);
        } else {
            line.setVisibility(View.VISIBLE);
            ViewGroup.LayoutParams lp = line.getLayoutParams();
            int targetW = Math.max(1, Math.round(decorGroup.getWidth() * frac));
            if (lp.width != targetW) {
                lp.width = targetW;
                line.setLayoutParams(lp);
            }
            line.bringToFront();
        }
    }
}
