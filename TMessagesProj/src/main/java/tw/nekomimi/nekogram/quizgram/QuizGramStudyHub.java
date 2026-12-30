package tw.nekomimi.nekogram.quizgram;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.CountDownTimer;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Student productivity toolkit created by Keshav Singh:
 * - Pomodoro Focus Timer (25 / 50 min) with optional auto Hide Personal Chats
 * - Daily Study Streak & Minutes Counter
 * - Saved Revision Notebook with 1-tap PDF Export
 */
public final class QuizGramStudyHub {

    private static final String PREFS = "quizgram_study_hub";
    private static final String KEY_NOTES_JSON = "saved_notes_json";
    private static final String KEY_STREAK_DAYS = "streak_days";
    private static final String KEY_LAST_STUDY_DATE = "last_study_date";
    private static final String KEY_TODAY_MINUTES = "today_minutes";
    private static final String KEY_TOTAL_SESSIONS = "total_sessions";

    private static CountDownTimer activeTimer;
    private static boolean timerRunning = false;
    private static long remainingMs = 0L;

    private QuizGramStudyHub() {
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static String todayKey() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
    }

    public static String getStudyStatusSummary(Context ctx) {
        if (ctx == null) return "Start a focus session";
        SharedPreferences p = prefs(ctx);
        int streak = p.getInt(KEY_STREAK_DAYS, 0);
        int mins = todayKey().equals(p.getString(KEY_LAST_STUDY_DATE, "")) ? p.getInt(KEY_TODAY_MINUTES, 0) : 0;
        if (timerRunning) {
            long s = remainingMs / 1000L;
            return String.format(Locale.US, "Running %02d:%02d · Today: %d min · Streak: %dd", s / 60L, s % 60L, mins, streak);
        }
        return String.format(Locale.US, "Today: %d min · Streak: %d days", mins, streak);
    }

    public static void showPomodoroDialog(BaseFragment fragment, Runnable onUpdated) {
        if (fragment == null) return;
        Activity activity = fragment.getParentActivity();
        if (activity == null) return;

        SharedPreferences p = prefs(activity);
        int streak = p.getInt(KEY_STREAK_DAYS, 0);
        int sessions = p.getInt(KEY_TOTAL_SESSIONS, 0);
        int todayMins = todayKey().equals(p.getString(KEY_LAST_STUDY_DATE, "")) ? p.getInt(KEY_TODAY_MINUTES, 0) : 0;

        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(AndroidUtilities.dp(24), AndroidUtilities.dp(12), AndroidUtilities.dp(24), AndroidUtilities.dp(12));

        TextView stats = new TextView(activity);
        stats.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f);
        stats.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        stats.setGravity(Gravity.CENTER);
        stats.setText("Today: " + todayMins + " min  ·  Streak: " + streak + " days  ·  Sessions: " + sessions);
        box.addView(stats, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 12));

        TextView clock = new TextView(activity);
        clock.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 32f);
        clock.setTypeface(AndroidUtilities.bold());
        clock.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4));
        clock.setGravity(Gravity.CENTER);
        if (timerRunning) {
            long s = remainingMs / 1000L;
            clock.setText(String.format(Locale.US, "%02d:%02d", s / 60L, s % 60L));
        } else {
            clock.setText("25:00");
        }
        box.addView(clock, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 8));

        TextView hint = new TextView(activity);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f);
        hint.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        hint.setGravity(Gravity.CENTER);
        hint.setText("Tip: Enable 'Hide Personal Chats' while studying for zero distractions.");
        box.addView(hint, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        AlertDialog.Builder builder = new AlertDialog.Builder(activity);
        builder.setTitle("Study Focus Timer · Keshav Singh");
        builder.setView(box);

        if (timerRunning) {
            builder.setPositiveButton("Stop Timer", (d, w) -> {
                stopTimer();
                Toast.makeText(activity, "Focus timer stopped.", Toast.LENGTH_SHORT).show();
                if (onUpdated != null) onUpdated.run();
            });
        } else {
            builder.setPositiveButton("Start 25 min", (d, w) -> {
                startTimer(activity, 25, onUpdated);
                Toast.makeText(activity, "25-min Focus Session started! Stay locked in.", Toast.LENGTH_SHORT).show();
            });
            builder.setNeutralButton("Start 50 min", (d, w) -> {
                startTimer(activity, 50, onUpdated);
                Toast.makeText(activity, "50-min Deep Study started! Best of luck.", Toast.LENGTH_SHORT).show();
            });
        }
        builder.setNegativeButton("Close", null);
        fragment.showDialog(builder.create());
    }

    private static void startTimer(Context ctx, int minutes, Runnable onUpdated) {
        stopTimer();
        timerRunning = true;
        remainingMs = minutes * 60L * 1000L;
        final Context appCtx = ctx.getApplicationContext();
        activeTimer = new CountDownTimer(remainingMs, 1000L) {
            @Override
            public void onTick(long millisUntilFinished) {
                remainingMs = millisUntilFinished;
            }

            @Override
            public void onFinish() {
                timerRunning = false;
                remainingMs = 0L;
                recordCompletedSession(appCtx, minutes);
                Toast.makeText(appCtx, "Great job! " + minutes + "-min study session completed!", Toast.LENGTH_LONG).show();
                if (onUpdated != null) onUpdated.run();
            }
        }.start();
        if (onUpdated != null) onUpdated.run();
    }

    private static void stopTimer() {
        if (activeTimer != null) {
            activeTimer.cancel();
            activeTimer = null;
        }
        timerRunning = false;
        remainingMs = 0L;
    }

    private static void recordCompletedSession(Context ctx, int minutes) {
        SharedPreferences p = prefs(ctx);
        String today = todayKey();
        String last = p.getString(KEY_LAST_STUDY_DATE, "");
        int streak = p.getInt(KEY_STREAK_DAYS, 0);
        int todayMins = today.equals(last) ? p.getInt(KEY_TODAY_MINUTES, 0) : 0;
        if (!today.equals(last)) {
            streak = streak + 1;
        }
        p.edit()
                .putString(KEY_LAST_STUDY_DATE, today)
                .putInt(KEY_STREAK_DAYS, Math.max(1, streak))
                .putInt(KEY_TODAY_MINUTES, todayMins + minutes)
                .putInt(KEY_TOTAL_SESSIONS, p.getInt(KEY_TOTAL_SESSIONS, 0) + 1)
                .apply();
    }

    // ---- Saved Revision Notebook ----

    public static void saveNote(Context ctx, String title, String content) {
        if (ctx == null || content == null || content.trim().isEmpty()) return;
        try {
            SharedPreferences p = prefs(ctx);
            JSONArray arr = new JSONArray(p.getString(KEY_NOTES_JSON, "[]"));
            JSONObject obj = new JSONObject();
            obj.put("t", title != null ? title.trim() : "Study Note");
            obj.put("c", content.trim());
            obj.put("d", new SimpleDateFormat("dd MMM, hh:mm a", Locale.US).format(new Date()));
            arr.put(obj);
            p.edit().putString(KEY_NOTES_JSON, arr.toString()).apply();
        } catch (Throwable ignored) {
        }
    }

    public static int getSavedNotesCount(Context ctx) {
        if (ctx == null) return 0;
        try {
            JSONArray arr = new JSONArray(prefs(ctx).getString(KEY_NOTES_JSON, "[]"));
            return arr.length();
        } catch (Throwable t) {
            return 0;
        }
    }

    public static void showNotebookDialog(BaseFragment fragment) {
        if (fragment == null) return;
        Activity activity = fragment.getParentActivity();
        if (activity == null) return;

        final StringBuilder fullText = new StringBuilder();
        int count = 0;
        try {
            JSONArray arr = new JSONArray(prefs(activity).getString(KEY_NOTES_JSON, "[]"));
            count = arr.length();
            for (int i = arr.length() - 1; i >= 0; i--) {
                JSONObject obj = arr.getJSONObject(i);
                fullText.append("★ ").append(obj.optString("t", "Note"))
                        .append("  (").append(obj.optString("d", "")).append(")\n")
                        .append(obj.optString("c", "")).append("\n\n----------------------------------\n\n");
            }
        } catch (Throwable ignored) {
        }

        ScrollView scroll = new ScrollView(activity);
        TextView tv = new TextView(activity);
        int pad = AndroidUtilities.dp(20);
        tv.setPadding(pad, pad / 2, pad, pad / 2);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f);
        tv.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        tv.setTextIsSelectable(true);
        tv.setText(count == 0 ? "No saved revision notes yet.\nTap ★ Save on any AI answer in QuizGram AI to keep it here for quick revision!" : fullText.toString());
        scroll.addView(tv);

        AlertDialog.Builder builder = new AlertDialog.Builder(activity);
        builder.setTitle("Revision Notebook (" + count + ")");
        builder.setView(scroll);
        if (count > 0) {
            final String exportBody = fullText.toString();
            builder.setPositiveButton("Export PDF", (d, w) -> {
                Toast.makeText(activity, "Saving notebook PDF...", Toast.LENGTH_SHORT).show();
                new Thread(() -> {
                    QuizGramPdfExporter.ExportResult res = QuizGramPdfExporter.exportTextToPdf(activity, "QuizGram Revision Notebook", exportBody);
                    AndroidUtilities.runOnUIThread(() -> {
                        if (res.success) {
                            Toast.makeText(activity, "Saved: " + res.displayPath, Toast.LENGTH_LONG).show();
                        } else {
                            Toast.makeText(activity, "Error: " + res.error, Toast.LENGTH_LONG).show();
                        }
                    });
                }).start();
            });
            builder.setNeutralButton("Clear All", (d, w) -> {
                prefs(activity).edit().putString(KEY_NOTES_JSON, "[]").apply();
                Toast.makeText(activity, "Revision notebook cleared.", Toast.LENGTH_SHORT).show();
            });
        }
        builder.setNegativeButton("Close", null);
        fragment.showDialog(builder.create());
    }
}
