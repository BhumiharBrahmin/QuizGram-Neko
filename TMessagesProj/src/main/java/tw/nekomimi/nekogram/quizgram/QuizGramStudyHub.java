package tw.nekomimi.nekogram.quizgram;

import android.app.Activity;
import android.app.DatePickerDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.CountDownTimer;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.EditText;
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
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

/**
 * Student productivity toolkit created by Keshav Singh:
 * - Pomodoro Focus Timer (25 / 50 min) with live Home header callback
 * - Daily Study Streak & Minutes Counter
 * - Exam Target Countdown (custom exam name + target date)
 * - Active Recall Flashcards deck from saved Revision Notebook notes
 * - Saved Revision Notebook with 1-tap PDF Export
 */
public final class QuizGramStudyHub {

    private static final String PREFS = "quizgram_study_hub";
    private static final String KEY_NOTES_JSON = "saved_notes_json";
    private static final String KEY_STREAK_DAYS = "streak_days";
    private static final String KEY_LAST_STUDY_DATE = "last_study_date";
    private static final String KEY_TODAY_MINUTES = "today_minutes";
    private static final String KEY_TOTAL_SESSIONS = "total_sessions";
    private static final String KEY_EXAM_NAME = "exam_name";
    private static final String KEY_EXAM_TARGET_MS = "exam_target_ms";

    private static CountDownTimer activeTimer;
    private static boolean timerRunning = false;
    private static long remainingMs = 0L;
    private static final List<Runnable> timerListeners = new CopyOnWriteArrayList<>();

    private QuizGramStudyHub() {
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static String todayKey() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
    }

    public static void addTimerListener(Runnable listener) {
        if (listener != null && !timerListeners.contains(listener)) {
            timerListeners.add(listener);
        }
    }

    public static void removeTimerListener(Runnable listener) {
        if (listener != null) {
            timerListeners.remove(listener);
        }
    }

    private static void notifyTimerListeners() {
        AndroidUtilities.runOnUIThread(() -> {
            for (Runnable r : timerListeners) {
                try {
                    r.run();
                } catch (Throwable ignored) {
                }
            }
        });
    }

    public static boolean isTimerRunning() {
        return timerRunning;
    }

    public static String getTimerShortLabel() {
        if (!timerRunning || remainingMs <= 0L) {
            return "Timer";
        }
        long s = remainingMs / 1000L;
        return String.format(Locale.US, "%02d:%02d", s / 60L, s % 60L);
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
        String cd = getExamCountdownShort(ctx);
        if (!cd.isEmpty()) {
            return String.format(Locale.US, "Today: %d min · Streak: %dd · %s", mins, streak, cd);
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
        clock.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 36f);
        clock.setTypeface(AndroidUtilities.bold());
        clock.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4));
        clock.setGravity(Gravity.CENTER);
        if (timerRunning) {
            long s = remainingMs / 1000L;
            clock.setText(String.format(Locale.US, "%02d:%02d", s / 60L, s % 60L));
        } else {
            clock.setText("25:00");
        }
        box.addView(clock, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 6));

        String cd = getExamCountdownLabel(activity);
        if (!cd.isEmpty()) {
            TextView cdView = new TextView(activity);
            cdView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f);
            cdView.setTypeface(AndroidUtilities.bold());
            cdView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4));
            cdView.setGravity(Gravity.CENTER);
            cdView.setText(cd);
            box.addView(cdView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 8));
        }

        TextView hint = new TextView(activity);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f);
        hint.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        hint.setGravity(Gravity.CENTER);
        hint.setText("Tip: Turn on 'Hide Personal Chats' during focus sessions for zero distractions.");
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
                Toast.makeText(activity, "25-min Focus Session started!", Toast.LENGTH_SHORT).show();
            });
            builder.setNeutralButton("Start 50 min", (d, w) -> {
                startTimer(activity, 50, onUpdated);
                Toast.makeText(activity, "50-min Deep Study started!", Toast.LENGTH_SHORT).show();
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
                notifyTimerListeners();
            }

            @Override
            public void onFinish() {
                timerRunning = false;
                remainingMs = 0L;
                recordCompletedSession(appCtx, minutes);
                notifyTimerListeners();
                Toast.makeText(appCtx, "Great job! " + minutes + "-min study session completed!", Toast.LENGTH_LONG).show();
                if (onUpdated != null) onUpdated.run();
            }
        }.start();
        notifyTimerListeners();
        if (onUpdated != null) onUpdated.run();
    }

    private static void stopTimer() {
        if (activeTimer != null) {
            activeTimer.cancel();
            activeTimer = null;
        }
        timerRunning = false;
        remainingMs = 0L;
        notifyTimerListeners();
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

    // ---- Exam Countdown ----

    public static String getExamCountdownShort(Context ctx) {
        if (ctx == null) return "";
        long target = prefs(ctx).getLong(KEY_EXAM_TARGET_MS, 0L);
        if (target <= 0L) return "";
        String name = prefs(ctx).getString(KEY_EXAM_NAME, "Exam");
        long diffDays = TimeUnit.MILLISECONDS.toDays(target - System.currentTimeMillis());
        if (diffDays < 0) return name + ": Done";
        if (diffDays == 0) return name + ": Today!";
        return name + ": " + diffDays + "d left";
    }

    public static String getExamCountdownLabel(Context ctx) {
        if (ctx == null) return "";
        long target = prefs(ctx).getLong(KEY_EXAM_TARGET_MS, 0L);
        if (target <= 0L) return "";
        String name = prefs(ctx).getString(KEY_EXAM_NAME, "Exam");
        String dateStr = new SimpleDateFormat("dd MMM yyyy", Locale.US).format(new Date(target));
        long diffDays = TimeUnit.MILLISECONDS.toDays(target - System.currentTimeMillis());
        if (diffDays < 0) return name + " (" + dateStr + ") completed";
        if (diffDays == 0) return "🎯 " + name + " is TODAY! Best of luck!";
        return "🎯 " + name + " in " + diffDays + " days (" + dateStr + ")";
    }

    public static void showExamCountdownDialog(BaseFragment fragment, Runnable onUpdated) {
        if (fragment == null) return;
        Activity activity = fragment.getParentActivity();
        if (activity == null) return;

        SharedPreferences p = prefs(activity);
        String currentName = p.getString(KEY_EXAM_NAME, "BPSC TRE 4.0");
        long currentTarget = p.getLong(KEY_EXAM_TARGET_MS, 0L);

        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(AndroidUtilities.dp(20), AndroidUtilities.dp(12), AndroidUtilities.dp(20), AndroidUtilities.dp(6));

        TextView label = new TextView(activity);
        label.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f);
        label.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        label.setText(currentTarget > 0 ? getExamCountdownLabel(activity) : "Set your target exam date to track days left every day.");
        box.addView(label, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 12));

        EditText nameInput = new EditText(activity);
        nameInput.setHint("Exam name (e.g. BPSC TRE 4.0)");
        nameInput.setText(currentName);
        nameInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        nameInput.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        nameInput.setHintTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteHintText));
        box.addView(nameInput, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        AlertDialog.Builder builder = new AlertDialog.Builder(activity);
        builder.setTitle("Exam Countdown");
        builder.setView(box);
        builder.setPositiveButton("Pick Date", (d, w) -> {
            String examName = nameInput.getText() != null ? nameInput.getText().toString().trim() : "Exam";
            if (examName.isEmpty()) examName = "Exam";
            final String finalName = examName;
            Calendar cal = Calendar.getInstance();
            if (currentTarget > System.currentTimeMillis()) {
                cal.setTimeInMillis(currentTarget);
            } else {
                cal.add(Calendar.DAY_OF_MONTH, 60);
            }
            DatePickerDialog dp = new DatePickerDialog(activity, (view, year, month, dayOfMonth) -> {
                Calendar target = Calendar.getInstance();
                target.set(year, month, dayOfMonth, 23, 59, 59);
                p.edit()
                        .putString(KEY_EXAM_NAME, finalName)
                        .putLong(KEY_EXAM_TARGET_MS, target.getTimeInMillis())
                        .apply();
                Toast.makeText(activity, getExamCountdownLabel(activity), Toast.LENGTH_LONG).show();
                if (onUpdated != null) onUpdated.run();
            }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH));
            dp.show();
        });
        if (currentTarget > 0L) {
            builder.setNeutralButton("Clear", (d, w) -> {
                p.edit().remove(KEY_EXAM_TARGET_MS).apply();
                Toast.makeText(activity, "Countdown cleared.", Toast.LENGTH_SHORT).show();
                if (onUpdated != null) onUpdated.run();
            });
        }
        builder.setNegativeButton("Close", null);
        fragment.showDialog(builder.create());
    }

    // ---- Saved Revision Notebook & Active Recall Flashcards ----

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

    public static void showFlashcardsDialog(BaseFragment fragment) {
        if (fragment == null) return;
        Activity activity = fragment.getParentActivity();
        if (activity == null) return;

        List<JSONObject> cards = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(prefs(activity).getString(KEY_NOTES_JSON, "[]"));
            for (int i = arr.length() - 1; i >= 0; i--) {
                cards.add(arr.getJSONObject(i));
            }
        } catch (Throwable ignored) {
        }

        if (cards.isEmpty()) {
            AlertDialog.Builder empty = new AlertDialog.Builder(activity);
            empty.setTitle("Flashcards (Active Recall)");
            empty.setMessage("No flashcards yet.\nTap ★ Save on any answer in QuizGram AI to automatically turn it into a quick revision flashcard!");
            empty.setPositiveButton("OK", null);
            fragment.showDialog(empty.create());
            return;
        }

        final int[] index = {0};
        final boolean[] revealed = {false};

        LinearLayout container = new LinearLayout(activity);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(AndroidUtilities.dp(20), AndroidUtilities.dp(12), AndroidUtilities.dp(20), AndroidUtilities.dp(10));

        TextView progress = new TextView(activity);
        progress.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f);
        progress.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        progress.setGravity(Gravity.CENTER);
        container.addView(progress, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));

        ScrollView scroll = new ScrollView(activity);
        TextView cardText = new TextView(activity);
        int pad = AndroidUtilities.dp(18);
        cardText.setPadding(pad, pad, pad, pad);
        cardText.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14.5f);
        cardText.setGravity(Gravity.CENTER_VERTICAL);
        cardText.setMinHeight(AndroidUtilities.dp(130));
        cardText.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        cardText.setBackground(Theme.createRoundRectDrawable(AndroidUtilities.dp(14), Theme.getColor(Theme.key_chat_inBubble)));
        scroll.addView(cardText);
        container.addView(scroll, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 190, 0, 0, 0, 8));

        TextView tapHint = new TextView(activity);
        tapHint.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f);
        tapHint.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4));
        tapHint.setGravity(Gravity.CENTER);
        container.addView(tapHint, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        Runnable render = () -> {
            JSONObject obj = cards.get(index[0]);
            progress.setText("Card " + (index[0] + 1) + " of " + cards.size() + "  ·  " + obj.optString("d", ""));
            if (!revealed[0]) {
                cardText.setText("TOPIC / QUESTION:\n\n" + obj.optString("t", "Study Note"));
                cardText.setTypeface(AndroidUtilities.bold());
                tapHint.setText("Tap card to reveal answer");
            } else {
                cardText.setText(obj.optString("c", ""));
                cardText.setTypeface(android.graphics.Typeface.DEFAULT);
                tapHint.setText("Tap card to hide answer");
            }
        };
        render.run();

        cardText.setOnClickListener(v -> {
            revealed[0] = !revealed[0];
            render.run();
        });

        AlertDialog.Builder builder = new AlertDialog.Builder(activity);
        builder.setTitle("Flashcards · Active Recall");
        builder.setView(container);
        builder.setPositiveButton("Next →", null);
        builder.setNeutralButton("← Prev", null);
        builder.setNegativeButton("Close", null);

        AlertDialog dialog = builder.create();
        dialog.setOnShowListener(di -> {
            if (dialog.getButton(AlertDialog.BUTTON_POSITIVE) != null) {
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                    index[0] = (index[0] + 1) % cards.size();
                    revealed[0] = false;
                    render.run();
                });
            }
            if (dialog.getButton(AlertDialog.BUTTON_NEUTRAL) != null) {
                dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
                    index[0] = (index[0] - 1 + cards.size()) % cards.size();
                    revealed[0] = false;
                    render.run();
                });
            }
        });
        fragment.showDialog(dialog);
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
