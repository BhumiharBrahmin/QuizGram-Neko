package tw.nekomimi.nekogram.quizgram;

import android.app.Activity;
import android.app.DatePickerDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.CountDownTimer;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AccountInstance;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

/**
 * Student focus & productivity hub created by Keshav Singh:
 * - Pomodoro Focus Timer (25 / 50 min) with live Home header ticker
 * - True Focus Mode whitelist: hides ALL DMs and non-selected groups while timer runs,
 *   restoring everything automatically when timer ends or stops
 * - Live Exam Countdown (Days HH:MM:SS) displayed directly in the Home header
 * - Active Recall Flashcards deck from saved Revision Notebook notes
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
    private static final String KEY_FOCUS_ALLOWED_IDS = "focus_allowed_dialog_ids";
    private static final String KEY_SELECTED_ONLY_MODE = "selected_only_mode";
    private static final String KEY_HEADER_MODE = "header_mode";
    private static final String KEY_CUSTOM_MOTTO = "custom_motto";
    private static final String KEY_DAILY_TARGET_MIN = "daily_target_min";
    private static final String KEY_DAILY_QUOTE_TEXT = "daily_quote_text";
    private static final String KEY_DAILY_QUOTE_DATE = "daily_quote_date";

    private static final String[] FALLBACK_QUOTES = new String[]{
            "आज की मेहनत, कल की सरकारी सीट।",
            "रिवीजन ही सफलता की असली चाबी है।",
            "छोटे लक्ष्य पूरे कर बड़ा मुकाम पाएँ।",
            "अनुशासन आज, सम्मान जीवन भर।",
            "धैर्य, अभ्यास और निरंतरता।",
            "हर सही उत्तर आत्मविश्वास बढ़ाता है।",
            "सपने वे हैं जो नींद न आने दें।",
            "एक अध्याय और — मंजिल थोड़ी करीब।",
            "कठिन विषय ही आपकी ताकत बनेंगे।",
            "कल से बेहतर आज की तैयारी रखें।",
            "सफलता रोज़ की छोटी आदतों का फल है।",
            "समय कम है, पर हौसला पूरा है।",
            "गलतियाँ सीखने की सबसे तेज़ सीढ़ी हैं।",
            "फ़ोकस ही सबसे बड़ी सुपरपावर है।",
            "निरंतर अभ्यास से सब आसान होता है।",
            "खुद पर विश्वास, आधी जीत पक्की।",
            "आज का एक घंटा कल का भविष्य बनाएगा।",
            "थकान अस्थायी है, सफलता स्थायी।",
            "शांत मन से पढ़ा गया ज्ञान याद रहता है।",
            "सटीकता और गति — दोनों साथ बढ़ाएँ।",
            "हर मॉक टेस्ट आपको तैयार बनाता है।",
            "पढ़ाई में ईमानदारी कभी व्यर्थ नहीं जाती।",
            "लक्ष्य स्पष्ट हो तो रास्ता मिल जाता है।",
            "बीपीएससी लक्ष्य: एकाग्र और अडिग रहें।",
            "दोहराव ही पक्की याददाश्त की नींव है।",
            "असफलता नहीं, केवल नया प्रयास है।",
            "एक-एक प्रश्न से रैंक बनती है।",
            "आज खुद को थोड़ा और बेहतर बनाएँ।",
            "संकल्प मजबूत हो तो जीत निश्चित है।",
            "किताबें आज मित्र, कल पहचान बनेंगी।"
    };

    private static CountDownTimer activeTimer;
    private static boolean timerRunning = false;
    private static long remainingMs = 0L;
    private static long timerTotalMs = 0L;
    private static volatile boolean selectedOnlyLoaded = false;
    private static volatile boolean selectedOnlyCached = false;
    private static volatile boolean headerPrefsLoaded = false;
    private static volatile int headerModeCached = 0; // 0=Exam+Days+Quote, 1=Streak+Quote, 2=Motto+Quote, 3=Date only
    private static volatile String customMottoCached = "मिशन बीपीएससी TRE 4.0";
    private static volatile int dailyTargetMinCached = 120;
    private static volatile String dailyQuoteCached = "";
    private static volatile String dailyQuoteDateCached = "";
    private static volatile boolean quoteFetchInFlight = false;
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

    private static void reloadAllDialogs() {
        AndroidUtilities.runOnUIThread(() -> {
            for (int acc = 0; acc < UserConfig.MAX_ACCOUNT_COUNT; acc++) {
                try {
                    if (UserConfig.getInstance(acc).isClientActivated()) {
                        NotificationCenter.getInstance(acc).postNotificationName(NotificationCenter.dialogsNeedReload);
                    }
                } catch (Throwable ignored) {
                }
            }
        });
    }

    public static boolean isTimerRunning() {
        return timerRunning;
    }

    // ---- 1-Tap Selected Chats Only (Zen Whitelist Mode — no timer needed) ----

    public static boolean isSelectedOnlyMode(Context ctx) {
        if (!selectedOnlyLoaded && ctx != null) {
            selectedOnlyCached = prefs(ctx).getBoolean(KEY_SELECTED_ONLY_MODE, false);
            selectedOnlyLoaded = true;
        }
        return selectedOnlyCached;
    }

    public static void setSelectedOnlyMode(Context ctx, boolean enabled) {
        selectedOnlyCached = enabled;
        selectedOnlyLoaded = true;
        if (ctx != null) {
            prefs(ctx).edit().putBoolean(KEY_SELECTED_ONLY_MODE, enabled).apply();
        }
        notifyTimerListeners();
        reloadAllDialogs();
    }

    public static boolean toggleSelectedOnlyMode(Context ctx) {
        boolean next = !isSelectedOnlyMode(ctx);
        setSelectedOnlyMode(ctx, next);
        return next;
    }

    // ---- Customizable Home Header & Study Persona Studio ----

    private static void ensureHeaderPrefs(Context ctx) {
        if (!headerPrefsLoaded && ctx != null) {
            SharedPreferences p = prefs(ctx);
            headerModeCached = p.getInt(KEY_HEADER_MODE, 0);
            String m = p.getString(KEY_CUSTOM_MOTTO, "मिशन बीपीएससी TRE 4.0");
            customMottoCached = (m == null || m.trim().isEmpty()) ? "मिशन बीपीएससी TRE 4.0" : m.trim();
            dailyTargetMinCached = Math.max(15, p.getInt(KEY_DAILY_TARGET_MIN, 120));
            dailyQuoteCached = p.getString(KEY_DAILY_QUOTE_TEXT, "");
            dailyQuoteDateCached = p.getString(KEY_DAILY_QUOTE_DATE, "");
            headerPrefsLoaded = true;
        }
    }

    public static String getExamTitleWithDays(Context ctx) {
        String name = getEffectiveExamName(ctx);
        long diff = getEffectiveExamTargetMs(ctx) - System.currentTimeMillis();
        if (diff <= 0L) {
            return name + " · आज परीक्षा";
        }
        long days = Math.max(1L, (diff + 86399999L) / 86400000L);
        return name + " · " + days + " दिन";
    }

    private static String getFallbackQuoteForToday() {
        int dayOfYear = Calendar.getInstance().get(Calendar.DAY_OF_YEAR);
        return FALLBACK_QUOTES[Math.abs(dayOfYear) % FALLBACK_QUOTES.length];
    }

    public static String getDailyQuote(Context ctx) {
        ensureHeaderPrefs(ctx);
        String today = todayKey();
        if (today.equals(dailyQuoteDateCached) && dailyQuoteCached != null && !dailyQuoteCached.trim().isEmpty()) {
            return dailyQuoteCached.trim();
        }
        // Trigger a single quiet daily Gemini fetch in the background (zero UI blocking)
        if (ctx != null && !quoteFetchInFlight) {
            refreshDailyQuoteAsync(ctx, false, null);
        }
        return getFallbackQuoteForToday();
    }

    public static void refreshDailyQuoteAsync(Context ctx, boolean force, Runnable onDone) {
        if (ctx == null || quoteFetchInFlight) return;
        ensureHeaderPrefs(ctx);
        final String today = todayKey();
        if (!force && today.equals(dailyQuoteDateCached) && dailyQuoteCached != null && !dailyQuoteCached.isEmpty()) {
            if (onDone != null) AndroidUtilities.runOnUIThread(onDone);
            return;
        }
        final Context appCtx = ctx.getApplicationContext();
        String geminiKey = QuizGramConfig.getGeminiKey(appCtx);
        if (geminiKey == null || geminiKey.trim().isEmpty()) {
            if (force && onDone != null) {
                int idx = Math.abs((int) (System.currentTimeMillis() / 1000L)) % FALLBACK_QUOTES.length;
                dailyQuoteCached = FALLBACK_QUOTES[idx];
                dailyQuoteDateCached = today;
                prefs(appCtx).edit().putString(KEY_DAILY_QUOTE_TEXT, dailyQuoteCached).putString(KEY_DAILY_QUOTE_DATE, today).apply();
                notifyTimerListeners();
                AndroidUtilities.runOnUIThread(onDone);
            }
            return;
        }
        quoteFetchInFlight = true;
        Thread t = new Thread(() -> {
            try {
                String sys = "You write one ultra-short inspiring Hindi study motivation line for a BPSC teacher exam student. Maximum 34 characters, single line, plain Hindi text only, no quotes, no emojis, no markdown, no bullets.";
                String user = "Give today's fresh crisp motivation line in Hindi (" + today + ").";
                String raw = QuizGramAiClient.askBestAvailableSync(appCtx, sys, user);
                if (raw != null) {
                    String cleaned = raw.replace("\n", " ").replace("\r", " ")
                            .replace("\"", "").replace("'", "").replace("*", "").replace("#", "")
                            .replaceAll("\\s+", " ").trim();
                    if (cleaned.length() > 42) {
                        int sp = cleaned.lastIndexOf(' ', 40);
                        cleaned = (sp > 14 ? cleaned.substring(0, sp) : cleaned.substring(0, 40)).trim() + "…";
                    }
                    if (!cleaned.isEmpty()) {
                        dailyQuoteCached = cleaned;
                        dailyQuoteDateCached = today;
                        prefs(appCtx).edit()
                                .putString(KEY_DAILY_QUOTE_TEXT, cleaned)
                                .putString(KEY_DAILY_QUOTE_DATE, today)
                                .apply();
                        notifyTimerListeners();
                    }
                }
            } catch (Throwable ignored) {
                // Keep offline fallback silently — never disturb user or crash
            } finally {
                quoteFetchInFlight = false;
                if (onDone != null) {
                    AndroidUtilities.runOnUIThread(onDone);
                }
            }
        }, "QuizGram-DailyQuote");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    public static String getHeaderTitle(Context ctx) {
        ensureHeaderPrefs(ctx);
        if (headerModeCached == 1 && ctx != null) {
            SharedPreferences p = prefs(ctx);
            int streak = p.getInt(KEY_STREAK_DAYS, 0);
            int mins = todayKey().equals(p.getString(KEY_LAST_STUDY_DATE, "")) ? p.getInt(KEY_TODAY_MINUTES, 0) : 0;
            return "Streak " + streak + "d · " + mins + "/" + dailyTargetMinCached + "m";
        }
        if (headerModeCached == 2) {
            return customMottoCached;
        }
        return getExamTitleWithDays(ctx);
    }

    public static String getHeaderSubtitle(Context ctx) {
        ensureHeaderPrefs(ctx);
        if (headerModeCached == 3) {
            return isSelectedOnlyMode(ctx) ? "Selected chats only" : null;
        }
        String quote = getDailyQuote(ctx);
        return isSelectedOnlyMode(ctx) ? ("Only · " + quote) : quote;
    }

    public static String getHeaderSummary(Context ctx) {
        ensureHeaderPrefs(ctx);
        if (headerModeCached == 1) return "Streak, target & daily quote";
        if (headerModeCached == 2) return "Custom motto & daily quote";
        if (headerModeCached == 3) return "Exam name & days only";
        return "Exam days & daily Gemini quote";
    }

    public static void showHeaderStudioDialog(BaseFragment fragment, Runnable onDone) {
        if (fragment == null) return;
        Activity activity = fragment.getParentActivity();
        if (activity == null) return;
        ensureHeaderPrefs(activity);

        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(AndroidUtilities.dp(20), AndroidUtilities.dp(10), AndroidUtilities.dp(20), AndroidUtilities.dp(6));

        TextView desc = new TextView(activity);
        desc.setText("Choose what appears in the top-left header of your chat list.");
        desc.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f);
        desc.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        box.addView(desc, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));

        final String[] modeLabels = new String[]{
                "Exam Name, Days & Daily Quote",
                "Study Streak & Daily Quote",
                "Custom Motto & Daily Quote",
                "Exam Name & Days Only"
        };
        final int[] pickedMode = new int[]{headerModeCached};
        final android.widget.RadioGroup rg = new android.widget.RadioGroup(activity);
        rg.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < modeLabels.length; i++) {
            android.widget.RadioButton rb = new android.widget.RadioButton(activity);
            rb.setId(1000 + i);
            rb.setText(modeLabels[i]);
            rb.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f);
            rb.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
            rb.setChecked(i == pickedMode[0]);
            rb.setPadding(AndroidUtilities.dp(4), AndroidUtilities.dp(7), AndroidUtilities.dp(4), AndroidUtilities.dp(7));
            rg.addView(rb);
        }
        rg.setOnCheckedChangeListener((g, id) -> pickedMode[0] = Math.max(0, id - 1000));
        box.addView(rg, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 12));

        TextView quotePreview = new TextView(activity);
        quotePreview.setText("Today: " + getDailyQuote(activity));
        quotePreview.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f);
        quotePreview.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4));
        quotePreview.setPadding(AndroidUtilities.dp(12), AndroidUtilities.dp(9), AndroidUtilities.dp(12), AndroidUtilities.dp(9));
        quotePreview.setBackground(Theme.createRoundRectDrawable(AndroidUtilities.dp(10), Theme.getColor(Theme.key_windowBackgroundGray)));
        box.addView(quotePreview, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 12));

        TextView mottoLbl = new TextView(activity);
        mottoLbl.setText("Custom Motto");
        mottoLbl.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f);
        mottoLbl.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        box.addView(mottoLbl);

        EditText mottoInput = new EditText(activity);
        mottoInput.setSingleLine(true);
        mottoInput.setText(customMottoCached);
        mottoInput.setHint("e.g. मिशन बीपीएससी TRE 4.0");
        mottoInput.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        box.addView(mottoInput, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 10));

        TextView targetLbl = new TextView(activity);
        targetLbl.setText("Daily Study Target (minutes)");
        targetLbl.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f);
        targetLbl.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        box.addView(targetLbl);

        EditText targetInput = new EditText(activity);
        targetInput.setSingleLine(true);
        targetInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        targetInput.setText(String.valueOf(dailyTargetMinCached));
        targetInput.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        box.addView(targetInput, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 4));

        ScrollView scroll = new ScrollView(activity);
        scroll.addView(box);

        AlertDialog.Builder builder = new AlertDialog.Builder(activity);
        builder.setTitle("Home Header");
        builder.setView(scroll);
        builder.setNeutralButton("New Quote", (d, w) -> {
            refreshDailyQuoteAsync(activity, true, () -> {
                Toast.makeText(activity, "Quote updated", Toast.LENGTH_SHORT).show();
                if (onDone != null) onDone.run();
            });
        });
        builder.setPositiveButton("Save", (d, w) -> {
            String newMotto = mottoInput.getText().toString().trim();
            if (newMotto.isEmpty()) newMotto = "मिशन बीपीएससी TRE 4.0";
            int newTarget = dailyTargetMinCached;
            try {
                newTarget = Math.max(15, Math.min(960, Integer.parseInt(targetInput.getText().toString().trim())));
            } catch (Throwable ignored) {
            }
            headerModeCached = pickedMode[0];
            customMottoCached = newMotto;
            dailyTargetMinCached = newTarget;
            headerPrefsLoaded = true;
            prefs(activity).edit()
                    .putInt(KEY_HEADER_MODE, headerModeCached)
                    .putString(KEY_CUSTOM_MOTTO, customMottoCached)
                    .putInt(KEY_DAILY_TARGET_MIN, dailyTargetMinCached)
                    .apply();
            notifyTimerListeners();
            Toast.makeText(activity, "Saved", Toast.LENGTH_SHORT).show();
            if (onDone != null) onDone.run();
        });
        builder.setNegativeButton("Cancel", null);
        fragment.showDialog(builder.create());
    }

    public static String getTimerShortLabel() {
        if (!timerRunning || remainingMs <= 0L) {
            return "Timer";
        }
        long s = remainingMs / 1000L;
        return String.format(Locale.US, "%02d:%02d", s / 60L, s % 60L);
    }

    // ---- Focus Mode Chat Whitelist ----

    public static Set<Long> getFocusAllowedDialogIds(Context ctx) {
        Set<Long> out = new HashSet<>();
        if (ctx == null) return out;
        String raw = prefs(ctx).getString(KEY_FOCUS_ALLOWED_IDS, "");
        if (raw == null || raw.trim().isEmpty()) return out;
        for (String part : raw.split(",")) {
            try {
                out.add(Long.parseLong(part.trim()));
            } catch (Throwable ignored) {
            }
        }
        return out;
    }

    public static void setFocusAllowedDialogIds(Context ctx, Set<Long> ids) {
        if (ctx == null) return;
        StringBuilder sb = new StringBuilder();
        if (ids != null) {
            for (Long id : ids) {
                if (id == null) continue;
                if (sb.length() > 0) sb.append(',');
                sb.append(id);
            }
        }
        prefs(ctx).edit().putString(KEY_FOCUS_ALLOWED_IDS, sb.toString()).apply();
        if (timerRunning) {
            reloadAllDialogs();
        }
    }

    public static String getFocusAllowedSummary(Context ctx) {
        Set<Long> ids = getFocusAllowedDialogIds(ctx);
        if (ids.isEmpty()) return "None selected (Saved Messages only during Focus)";
        return ids.size() + " study chat" + (ids.size() == 1 ? "" : "s") + " allowed during Focus";
    }

    public static void showFocusAllowedChatsDialog(BaseFragment fragment, int currentAccount, Runnable onDone) {
        if (fragment == null) return;
        Activity activity = fragment.getParentActivity();
        if (activity == null) return;

        MessagesController mc = AccountInstance.getInstance(currentAccount).getMessagesController();
        long myId = AccountInstance.getInstance(currentAccount).getUserConfig().getClientUserId();
        ArrayList<TLRPC.Dialog> dialogs = mc.getDialogs(0);
        Set<Long> selected = getFocusAllowedDialogIds(activity);

        ScrollView scroll = new ScrollView(activity);
        LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(AndroidUtilities.dp(16), AndroidUtilities.dp(8), AndroidUtilities.dp(16), AndroidUtilities.dp(8));
        scroll.addView(list);

        TextView hint = new TextView(activity);
        hint.setText("Only selected chats & Saved Messages stay visible while Focus Timer is running. Everything else hides automatically and returns when the timer ends.");
        hint.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f);
        hint.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        hint.setPadding(AndroidUtilities.dp(4), 0, AndroidUtilities.dp(4), AndroidUtilities.dp(10));
        list.addView(hint);

        int shown = 0;
        if (dialogs != null) {
            for (int i = 0; i < dialogs.size(); i++) {
                TLRPC.Dialog d = dialogs.get(i);
                if (d == null || d instanceof TLRPC.TL_dialogFolder || d.id == myId) continue;
                String title;
                String tag;
                if (d.id < 0) {
                    TLRPC.Chat chat = mc.getChat(-d.id);
                    if (chat == null) continue;
                    title = chat.title != null ? chat.title : "Group";
                    tag = chat.broadcast ? "Channel" : "Group";
                } else if (DialogObject.isUserDialog(d.id)) {
                    TLRPC.User u = mc.getUser(d.id);
                    if (u == null || !u.bot) continue; // Only show bots/groups/channels, never personal DMs
                    title = u.first_name != null ? u.first_name : "Bot";
                    tag = "Bot";
                } else {
                    continue;
                }
                final long dialogId = d.id;
                CheckBox cb = new CheckBox(activity);
                cb.setText(title + "  (" + tag + ")");
                cb.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f);
                cb.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
                cb.setChecked(selected.contains(dialogId));
                cb.setPadding(AndroidUtilities.dp(6), AndroidUtilities.dp(8), AndroidUtilities.dp(6), AndroidUtilities.dp(8));
                cb.setOnCheckedChangeListener((btn, isChecked) -> {
                    if (isChecked) selected.add(dialogId);
                    else selected.remove(dialogId);
                });
                list.addView(cb, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
                shown++;
                if (shown >= 80) break;
            }
        }

        if (shown == 0) {
            TextView empty = new TextView(activity);
            empty.setText("No groups, channels, or quiz bots found yet.");
            empty.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
            empty.setPadding(AndroidUtilities.dp(4), AndroidUtilities.dp(12), AndroidUtilities.dp(4), AndroidUtilities.dp(12));
            list.addView(empty);
        }

        AlertDialog.Builder builder = new AlertDialog.Builder(activity);
        builder.setTitle("Focus Mode · Allowed Chats");
        builder.setView(scroll);
        builder.setPositiveButton("Save", (d, w) -> {
            setFocusAllowedDialogIds(activity, selected);
            Toast.makeText(activity, "Saved: " + selected.size() + " allowed chats", Toast.LENGTH_SHORT).show();
            if (onDone != null) onDone.run();
        });
        builder.setNeutralButton("Clear All", (d, w) -> {
            setFocusAllowedDialogIds(activity, new HashSet<>());
            Toast.makeText(activity, "Focus whitelist cleared", Toast.LENGTH_SHORT).show();
            if (onDone != null) onDone.run();
        });
        builder.setNegativeButton("Cancel", null);
        fragment.showDialog(builder.create());
    }

    public static String getStudyStatusSummary(Context ctx) {
        if (ctx == null) return "Start a focus session";
        SharedPreferences p = prefs(ctx);
        int streak = p.getInt(KEY_STREAK_DAYS, 0);
        int mins = todayKey().equals(p.getString(KEY_LAST_STUDY_DATE, "")) ? p.getInt(KEY_TODAY_MINUTES, 0) : 0;
        if (timerRunning) {
            long s = remainingMs / 1000L;
            return String.format(Locale.US, "Focus ON %02d:%02d · Today %dm · Streak %dd", s / 60L, s % 60L, mins, streak);
        }
        return String.format(Locale.US, "Today: %d min · Streak: %d days", mins, streak);
    }

    public static void showPomodoroDialog(BaseFragment fragment, Runnable onUpdated) {
        if (fragment == null) return;
        Activity activity = fragment.getParentActivity();
        if (activity == null) return;
        final int account = fragment.getCurrentAccount();

        SharedPreferences p = prefs(activity);
        int streak = p.getInt(KEY_STREAK_DAYS, 0);
        int sessions = p.getInt(KEY_TOTAL_SESSIONS, 0);
        int todayMins = todayKey().equals(p.getString(KEY_LAST_STUDY_DATE, "")) ? p.getInt(KEY_TODAY_MINUTES, 0) : 0;

        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(AndroidUtilities.dp(24), AndroidUtilities.dp(12), AndroidUtilities.dp(24), AndroidUtilities.dp(10));

        TextView stats = new TextView(activity);
        stats.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f);
        stats.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        stats.setGravity(Gravity.CENTER);
        stats.setText("Today: " + todayMins + "m  ·  Streak: " + streak + "d  ·  Sessions: " + sessions);
        box.addView(stats, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 12));

        TextView clock = new TextView(activity);
        clock.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 38f);
        clock.setTypeface(AndroidUtilities.bold());
        clock.setTextColor(timerRunning ? 0xFF10B981 : Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4));
        clock.setGravity(Gravity.CENTER);
        if (timerRunning) {
            long s = remainingMs / 1000L;
            clock.setText(String.format(Locale.US, "%02d:%02d", s / 60L, s % 60L));
        } else {
            clock.setText("25:00");
        }
        box.addView(clock, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 6));

        String liveCd = getLiveCountdownHeader(activity);
        if (!liveCd.isEmpty()) {
            TextView cdView = new TextView(activity);
            cdView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f);
            cdView.setTypeface(AndroidUtilities.bold());
            cdView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4));
            cdView.setGravity(Gravity.CENTER);
            cdView.setText(liveCd);
            box.addView(cdView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));
        }

        TextView allowedBtn = new TextView(activity);
        allowedBtn.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f);
        allowedBtn.setTypeface(AndroidUtilities.bold());
        allowedBtn.setGravity(Gravity.CENTER);
        allowedBtn.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4));
        allowedBtn.setPadding(AndroidUtilities.dp(14), AndroidUtilities.dp(9), AndroidUtilities.dp(14), AndroidUtilities.dp(9));
        allowedBtn.setBackground(Theme.createRoundRectDrawable(AndroidUtilities.dp(10), Theme.getColor(Theme.key_windowBackgroundGray)));
        allowedBtn.setText("Allowed Chats: " + getFocusAllowedDialogIds(activity).size() + " selected");
        allowedBtn.setOnClickListener(v -> showFocusAllowedChatsDialog(fragment, account, () -> {
            allowedBtn.setText("Allowed Chats: " + getFocusAllowedDialogIds(activity).size() + " selected");
            if (onUpdated != null) onUpdated.run();
        }));
        box.addView(allowedBtn, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 4, 0, 6));

        TextView hint = new TextView(activity);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11.5f);
        hint.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        hint.setGravity(Gravity.CENTER);
        hint.setText("During Focus Mode, all DMs & other groups hide automatically until the timer ends.");
        box.addView(hint, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 4, 0, 0));

        AlertDialog.Builder builder = new AlertDialog.Builder(activity);
        builder.setTitle("Focus Mode");
        builder.setView(box);

        if (timerRunning) {
            builder.setPositiveButton("Stop Focus", (d, w) -> {
                stopTimer();
                reloadAllDialogs();
                Toast.makeText(activity, "Focus Mode OFF — all chats restored", Toast.LENGTH_SHORT).show();
                if (onUpdated != null) onUpdated.run();
            });
        } else {
            builder.setPositiveButton("Start 25 min", (d, w) -> {
                startTimer(activity, 25, onUpdated);
                Toast.makeText(activity, "Focus Mode ON (25 min) — distractions hidden", Toast.LENGTH_SHORT).show();
            });
            builder.setNeutralButton("Start 50 min", (d, w) -> {
                startTimer(activity, 50, onUpdated);
                Toast.makeText(activity, "Focus Mode ON (50 min) — distractions hidden", Toast.LENGTH_SHORT).show();
            });
        }
        builder.setNegativeButton("Close", null);
        fragment.showDialog(builder.create());
    }

    public static float getTimerProgressFraction() {
        if (!timerRunning || timerTotalMs <= 0L) return 0f;
        float done = 1f - ((float) remainingMs / (float) timerTotalMs);
        return Math.max(0.01f, Math.min(1f, done));
    }

    private static void startTimer(Context ctx, int minutes, Runnable onUpdated) {
        stopTimer();
        timerRunning = true;
        remainingMs = minutes * 60L * 1000L;
        timerTotalMs = remainingMs;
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
                reloadAllDialogs();
                Toast.makeText(appCtx, "Session complete (" + minutes + " min)! All chats restored.", Toast.LENGTH_LONG).show();
                if (onUpdated != null) onUpdated.run();
            }
        }.start();
        notifyTimerListeners();
        reloadAllDialogs();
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

    // ---- Live Exam Countdown (Days HH:MM:SS) ----

    private static long getDefaultExamTargetMs() {
        Calendar cal = Calendar.getInstance();
        cal.set(2027, Calendar.APRIL, 24, 9, 0, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal.getTimeInMillis();
    }

    public static long getEffectiveExamTargetMs(Context ctx) {
        if (ctx == null) return getDefaultExamTargetMs();
        long saved = prefs(ctx).getLong(KEY_EXAM_TARGET_MS, 0L);
        return saved > 0L ? saved : getDefaultExamTargetMs();
    }

    public static String getEffectiveExamName(Context ctx) {
        if (ctx == null) return "BPSC TRE 4.0";
        String n = prefs(ctx).getString(KEY_EXAM_NAME, "BPSC TRE 4.0");
        return (n == null || n.trim().isEmpty()) ? "BPSC TRE 4.0" : n.trim();
    }

    public static boolean hasExamCountdown(Context ctx) {
        return ctx != null;
    }

    private static volatile long cachedTitleMs = -1L;
    private static volatile String cachedTitleName = "";
    private static volatile String cachedTitleResult = "";

    public static String getExamTitleWithDate(Context ctx) {
        String name = getEffectiveExamName(ctx);
        long targetMs = getEffectiveExamTargetMs(ctx);
        if (targetMs == cachedTitleMs && name.equals(cachedTitleName) && !cachedTitleResult.isEmpty()) {
            return cachedTitleResult;
        }
        String dateStr = new SimpleDateFormat("dd MMM yyyy", Locale.US).format(new Date(targetMs));
        cachedTitleMs = targetMs;
        cachedTitleName = name;
        cachedTitleResult = name + " · " + dateStr;
        return cachedTitleResult;
    }

    public static String getExamTimerOnly(Context ctx) {
        long diff = getEffectiveExamTargetMs(ctx) - System.currentTimeMillis();
        if (diff <= 0L) {
            return "Exam Day!";
        }
        long totalSec = diff / 1000L;
        long days = totalSec / 86400L;
        long hours = (totalSec % 86400L) / 3600L;
        long mins = (totalSec % 3600L) / 60L;
        long secs = totalSec % 60L;
        return String.format(Locale.US, "%dd %02d:%02d:%02d", days, hours, mins, secs);
    }

    public static String getLiveCountdownHeader(Context ctx) {
        if (ctx == null) return "";
        return getEffectiveExamName(ctx) + " · " + getExamTimerOnly(ctx);
    }

    public static String getExamCountdownShort(Context ctx) {
        if (ctx == null) return "";
        long target = prefs(ctx).getLong(KEY_EXAM_TARGET_MS, 0L);
        if (target <= 0L) return "";
        String name = prefs(ctx).getString(KEY_EXAM_NAME, "Exam");
        long diffDays = TimeUnit.MILLISECONDS.toDays(target - System.currentTimeMillis());
        if (diffDays < 0) return name + ": Done";
        if (diffDays == 0) return name + ": Today";
        return name + ": " + diffDays + "d left";
    }

    public static String getExamCountdownLabel(Context ctx) {
        if (ctx == null) return "";
        long target = prefs(ctx).getLong(KEY_EXAM_TARGET_MS, 0L);
        if (target <= 0L) return "";
        String dateStr = new SimpleDateFormat("dd MMM yyyy", Locale.US).format(new Date(target));
        return getLiveCountdownHeader(ctx) + " (" + dateStr + ")";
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
        label.setText(currentTarget > 0 ? getExamCountdownLabel(activity) : "Set your target exam date to show a live countdown right on the Home screen.");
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
                target.set(year, month, dayOfMonth, 9, 0, 0);
                p.edit()
                        .putString(KEY_EXAM_NAME, finalName)
                        .putLong(KEY_EXAM_TARGET_MS, target.getTimeInMillis())
                        .apply();
                notifyTimerListeners();
                Toast.makeText(activity, getLiveCountdownHeader(activity), Toast.LENGTH_LONG).show();
                if (onUpdated != null) onUpdated.run();
            }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH));
            dp.show();
        });
        if (currentTarget > 0L) {
            builder.setNeutralButton("Clear", (d, w) -> {
                p.edit().remove(KEY_EXAM_TARGET_MS).apply();
                notifyTimerListeners();
                Toast.makeText(activity, "Countdown cleared", Toast.LENGTH_SHORT).show();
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
            empty.setTitle("Flashcards");
            empty.setMessage("No flashcards saved yet.\nTap Save on any answer in QuizGram AI to build your personal revision deck.");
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
                cardText.setText("QUESTION / TOPIC\n\n" + obj.optString("t", "Study Note"));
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
        builder.setTitle("Flashcards");
        builder.setView(container);
        builder.setPositiveButton("Next", null);
        builder.setNeutralButton("Prev", null);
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
                fullText.append("• ").append(obj.optString("t", "Note"))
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
        tv.setText(count == 0 ? "No saved revision notes yet.\nSave any answer from QuizGram AI to keep it here for quick revision." : fullText.toString());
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
                Toast.makeText(activity, "Revision notebook cleared", Toast.LENGTH_SHORT).show();
            });
        }
        builder.setNegativeButton("Close", null);
        fragment.showDialog(builder.create());
    }
}
