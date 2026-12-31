package tw.nekomimi.nekogram.quizgram;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.BuildVars;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.EditTextBoldCursor;
import org.telegram.ui.Components.LayoutHelper;

import tw.nekomimi.nekogram.Extra;

public class QuizGramConfig {

    private static final String PREFS_NAME = "quizgram_config";

    private static final String KEY_API_ID = "tg_api_id";
    private static final String KEY_API_HASH = "tg_api_hash";

    private static final String KEY_GEMINI_KEY = "ai_gemini_key";
    private static final String KEY_GEMINI_MODEL = "ai_gemini_model";
    private static final String KEY_OPENAI_KEY = "ai_openai_key";
    private static final String KEY_OPENAI_ENDPOINT = "ai_openai_endpoint";
    private static final String KEY_OPENAI_MODEL = "ai_openai_model";
    private static final String KEY_META_KEY = "ai_meta_key";
    private static final String KEY_META_ENDPOINT = "ai_meta_endpoint";
    private static final String KEY_META_MODEL = "ai_meta_model";
    private static final String KEY_AI_MODE = "ai_mode";

    private static final String KEY_HIDE_PERSONAL_CHATS = "hide_personal_chats";
    private static final String KEY_CACHE_LIMIT_MB = "cache_limit_mb";
    private static final String KEY_FORCE_120_FPS = "force_120_fps";
    private static final String KEY_TAB_TITLE_PREFIX = "tab_title_";
    private static final String KEY_HIDE_UNREAD_COUNTS = "hide_unread_counts";

    private static volatile boolean hideUnreadLoaded = false;
    private static volatile boolean hideUnreadCached = true;

    public static boolean isHideUnreadCounts(Context context) {
        if (!hideUnreadLoaded) {
            SharedPreferences prefs = getPrefs(context);
            if (prefs != null) {
                hideUnreadCached = prefs.getBoolean(KEY_HIDE_UNREAD_COUNTS, true);
                hideUnreadLoaded = true;
            }
        }
        return hideUnreadCached;
    }

    public static void setHideUnreadCounts(Context context, boolean hide) {
        hideUnreadCached = hide;
        hideUnreadLoaded = true;
        SharedPreferences prefs = getPrefs(context);
        if (prefs != null) {
            prefs.edit().putBoolean(KEY_HIDE_UNREAD_COUNTS, hide).apply();
        }
    }

    public static final int DEFAULT_CACHE_LIMIT_MB = 300;

    public static final int MODE_ALL = 0;
    public static final int MODE_GEMINI = 1;
    public static final int MODE_OPENAI = 2;
    public static final int MODE_META = 3;

    public static final String DEFAULT_GEMINI_MODEL = "gemini-2.5-flash";
    public static final String DEFAULT_OPENAI_ENDPOINT = "https://api.openai.com/v1/chat/completions";
    public static final String DEFAULT_OPENAI_MODEL = "gpt-4o-mini";
    public static final String DEFAULT_META_ENDPOINT = "https://api.meta.ai/v1/chat/completions";
    public static final String DEFAULT_META_MODEL = "muse-spark-1.3";

    private static boolean defaultsCaptured = false;
    private static int defaultApiId = 0;
    private static String defaultApiHash = "";

    private static void captureDefaults() {
        if (!defaultsCaptured) {
            defaultApiId = Extra.APP_ID;
            defaultApiHash = sanitize(Extra.APP_HASH);
            defaultsCaptured = true;
        }
    }

    private static String sanitize(String value) {
        if (value == null) {
            return "";
        }
        String trimmed = value.trim();
        if ("null".equalsIgnoreCase(trimmed)) {
            return "";
        }
        return trimmed;
    }

    private static SharedPreferences getPrefs(Context context) {
        Context ctx = context != null ? context : ApplicationLoader.applicationContext;
        if (ctx == null) {
            return null;
        }
        return ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static void applyApiCredentials(Context context) {
        captureDefaults();
        int apiId = defaultApiId;
        String apiHash = defaultApiHash;

        SharedPreferences prefs = getPrefs(context);
        if (prefs != null) {
            int savedId = prefs.getInt(KEY_API_ID, 0);
            String savedHash = sanitize(prefs.getString(KEY_API_HASH, ""));
            if (savedId > 0 && !savedHash.isEmpty()) {
                apiId = savedId;
                apiHash = savedHash;
            }
        }

        Extra.APP_ID = apiId;
        Extra.APP_HASH = apiHash;
        BuildVars.APP_ID = apiId;
        BuildVars.APP_HASH = apiHash;
    }

    public static boolean hasValidApiCredentials() {
        return BuildVars.APP_ID > 0 && !sanitize(BuildVars.APP_HASH).isEmpty();
    }

    public static int getSavedApiId(Context context) {
        SharedPreferences prefs = getPrefs(context);
        return prefs != null ? prefs.getInt(KEY_API_ID, 0) : 0;
    }

    public static String getSavedApiHash(Context context) {
        SharedPreferences prefs = getPrefs(context);
        return prefs != null ? sanitize(prefs.getString(KEY_API_HASH, "")) : "";
    }

    public static void saveApiCredentials(Context context, int apiId, String apiHash) {
        captureDefaults();
        SharedPreferences prefs = getPrefs(context);
        if (prefs != null) {
            prefs.edit()
                    .putInt(KEY_API_ID, apiId)
                    .putString(KEY_API_HASH, sanitize(apiHash))
                    .apply();
        }
        applyApiCredentials(context);
    }

    public static void clearApiCredentials(Context context) {
        captureDefaults();
        SharedPreferences prefs = getPrefs(context);
        if (prefs != null) {
            prefs.edit()
                    .remove(KEY_API_ID)
                    .remove(KEY_API_HASH)
                    .apply();
        }
        applyApiCredentials(context);
    }

    public static String getGeminiKey(Context context) {
        SharedPreferences prefs = getPrefs(context);
        return prefs != null ? sanitize(prefs.getString(KEY_GEMINI_KEY, "")) : "";
    }

    public static String getGeminiModel(Context context) {
        SharedPreferences prefs = getPrefs(context);
        String v = prefs != null ? sanitize(prefs.getString(KEY_GEMINI_MODEL, "")) : "";
        return v.isEmpty() ? DEFAULT_GEMINI_MODEL : v;
    }

    public static String getOpenAiKey(Context context) {
        SharedPreferences prefs = getPrefs(context);
        return prefs != null ? sanitize(prefs.getString(KEY_OPENAI_KEY, "")) : "";
    }

    public static String getOpenAiEndpoint(Context context) {
        SharedPreferences prefs = getPrefs(context);
        String v = prefs != null ? sanitize(prefs.getString(KEY_OPENAI_ENDPOINT, "")) : "";
        return v.isEmpty() ? DEFAULT_OPENAI_ENDPOINT : v;
    }

    public static String getOpenAiModel(Context context) {
        SharedPreferences prefs = getPrefs(context);
        String v = prefs != null ? sanitize(prefs.getString(KEY_OPENAI_MODEL, "")) : "";
        return v.isEmpty() ? DEFAULT_OPENAI_MODEL : v;
    }

    public static String getMetaKey(Context context) {
        SharedPreferences prefs = getPrefs(context);
        return prefs != null ? sanitize(prefs.getString(KEY_META_KEY, "")) : "";
    }

    public static String getMetaEndpoint(Context context) {
        SharedPreferences prefs = getPrefs(context);
        String v = prefs != null ? sanitize(prefs.getString(KEY_META_ENDPOINT, "")) : "";
        return v.isEmpty() ? DEFAULT_META_ENDPOINT : v;
    }

    public static String getMetaModel(Context context) {
        SharedPreferences prefs = getPrefs(context);
        String v = prefs != null ? sanitize(prefs.getString(KEY_META_MODEL, "")) : "";
        return v.isEmpty() ? DEFAULT_META_MODEL : v;
    }

    public static int getAiMode(Context context) {
        SharedPreferences prefs = getPrefs(context);
        int mode = prefs != null ? prefs.getInt(KEY_AI_MODE, MODE_ALL) : MODE_ALL;
        if (mode < MODE_ALL || mode > MODE_META) {
            return MODE_ALL;
        }
        return mode;
    }

    public static void setAiMode(Context context, int mode) {
        SharedPreferences prefs = getPrefs(context);
        if (prefs != null) {
            prefs.edit().putInt(KEY_AI_MODE, mode).apply();
        }
    }

    public static void saveAiSettings(
            Context context,
            String geminiKey, String geminiModel,
            String openAiKey, String openAiEndpoint, String openAiModel,
            String metaKey, String metaEndpoint, String metaModel
    ) {
        SharedPreferences prefs = getPrefs(context);
        if (prefs == null) {
            return;
        }
        prefs.edit()
                .putString(KEY_GEMINI_KEY, sanitize(geminiKey))
                .putString(KEY_GEMINI_MODEL, sanitize(geminiModel))
                .putString(KEY_OPENAI_KEY, sanitize(openAiKey))
                .putString(KEY_OPENAI_ENDPOINT, sanitize(openAiEndpoint))
                .putString(KEY_OPENAI_MODEL, sanitize(openAiModel))
                .putString(KEY_META_KEY, sanitize(metaKey))
                .putString(KEY_META_ENDPOINT, sanitize(metaEndpoint))
                .putString(KEY_META_MODEL, sanitize(metaModel))
                .apply();
    }

    public static int countConfiguredAiProviders(Context context) {
        int count = 0;
        if (!getGeminiKey(context).isEmpty()) count++;
        if (!getOpenAiKey(context).isEmpty()) count++;
        if (!getMetaKey(context).isEmpty()) count++;
        return count;
    }

    public static void showApiCredentialsDialog(BaseFragment fragment, Runnable onSaved) {
        if (fragment == null) {
            return;
        }
        Activity activity = fragment.getParentActivity();
        if (activity == null) {
            return;
        }

        LinearLayout container = new LinearLayout(activity);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(AndroidUtilities.dp(24), AndroidUtilities.dp(8), AndroidUtilities.dp(24), AndroidUtilities.dp(4));

        TextView note = new TextView(activity);
        note.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        note.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        note.setText("Enter your Telegram API ID and API Hash from my.telegram.org. Stored privately on this device only (never uploaded).");
        container.addView(note, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 12));

        TextView idLabel = createFieldLabel(activity, "API ID (digits only)");
        container.addView(idLabel, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 2));

        EditTextBoldCursor apiIdInput = createInputField(activity, "e.g. 12345678", InputType.TYPE_CLASS_NUMBER);
        int currentId = BuildVars.APP_ID > 0 ? BuildVars.APP_ID : getSavedApiId(activity);
        if (currentId > 0) {
            apiIdInput.setText(String.valueOf(currentId));
        }
        container.addView(apiIdInput, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 42, 0, 0, 0, 10));

        TextView hashLabel = createFieldLabel(activity, "API Hash (32-character hex)");
        container.addView(hashLabel, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 2));

        EditTextBoldCursor apiHashInput = createInputField(activity, "Paste api_hash", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        String currentHash = sanitize(BuildVars.APP_HASH);
        if (!currentHash.isEmpty()) {
            apiHashInput.setText(currentHash);
        }
        container.addView(apiHashInput, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 42, 0, 0, 0, 6));

        TextView status = new TextView(activity);
        status.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        status.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4));
        status.setText(hasValidApiCredentials()
                ? "Current status: Configured (restart app if switching keys)"
                : "Current status: Not configured yet");
        container.addView(status, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 4, 0, 4));

        ScrollView scrollView = new ScrollView(activity);
        scrollView.addView(container);

        AlertDialog.Builder builder = new AlertDialog.Builder(activity);
        builder.setTitle("Telegram API Setup");
        builder.setView(scrollView);
        builder.setPositiveButton("Save", (dialog, which) -> {
            String idText = apiIdInput.getText().toString().trim();
            String hashText = apiHashInput.getText().toString().trim();
            int parsedId = 0;
            try {
                parsedId = Integer.parseInt(idText);
            } catch (Exception ignore) {
            }
            if (parsedId <= 0 || hashText.length() < 16) {
                Toast.makeText(activity, "Please enter a valid numeric API ID and API Hash.", Toast.LENGTH_LONG).show();
                return;
            }
            saveApiCredentials(activity, parsedId, hashText);
            try {
                for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
                    ConnectionsManager.getInstance(a).cleanup(false);
                }
            } catch (Throwable ignore) {
            }
            Toast.makeText(activity, "API credentials saved! Restart app if login reports API_ID_INVALID.", Toast.LENGTH_LONG).show();
            if (onSaved != null) {
                onSaved.run();
            }
        });
        builder.setNeutralButton("Reset", (dialog, which) -> {
            clearApiCredentials(activity);
            Toast.makeText(activity, "Reset to build default API credentials.", Toast.LENGTH_SHORT).show();
            if (onSaved != null) {
                onSaved.run();
            }
        });
        builder.setNegativeButton("Cancel", null);
        fragment.showDialog(builder.create());
    }

    public static void showAiKeysDialog(BaseFragment fragment, Runnable onSaved) {
        if (fragment == null) {
            return;
        }
        Activity activity = fragment.getParentActivity();
        if (activity == null) {
            return;
        }

        LinearLayout container = new LinearLayout(activity);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(AndroidUtilities.dp(24), AndroidUtilities.dp(8), AndroidUtilities.dp(24), AndroidUtilities.dp(8));

        TextView note = new TextView(activity);
        note.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f);
        note.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        note.setText("All API keys are stored only on your device. Leave any provider empty to skip it. In \"All 3\" mode, every configured AI answers simultaneously.");
        container.addView(note, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 12));

        // Google Gemini
        container.addView(createSectionHeader(activity, "1. Google Gemini", 0xFF4285F4),
                LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 4));
        container.addView(createFieldLabel(activity, "Gemini API Key"),
                LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        EditTextBoldCursor geminiKeyInput = createSecretField(activity, "AIza... or Auth key", getGeminiKey(activity));
        container.addView(geminiKeyInput, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 40, 0, 0, 0, 6));
        container.addView(createFieldLabel(activity, "Gemini Model ID"),
                LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        EditTextBoldCursor geminiModelInput = createPlainField(activity, DEFAULT_GEMINI_MODEL, getGeminiModel(activity));
        container.addView(geminiModelInput, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 40, 0, 0, 0, 12));

        // OpenAI ChatGPT
        container.addView(createSectionHeader(activity, "2. OpenAI (ChatGPT)", 0xFF10A37F),
                LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 4, 0, 4));
        container.addView(createFieldLabel(activity, "OpenAI API Key"),
                LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        EditTextBoldCursor openAiKeyInput = createSecretField(activity, "sk-...", getOpenAiKey(activity));
        container.addView(openAiKeyInput, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 40, 0, 0, 0, 6));
        container.addView(createFieldLabel(activity, "OpenAI Model ID"),
                LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        EditTextBoldCursor openAiModelInput = createPlainField(activity, DEFAULT_OPENAI_MODEL, getOpenAiModel(activity));
        container.addView(openAiModelInput, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 40, 0, 0, 0, 6));
        container.addView(createFieldLabel(activity, "OpenAI Endpoint URL"),
                LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        EditTextBoldCursor openAiEndpointInput = createPlainField(activity, DEFAULT_OPENAI_ENDPOINT, getOpenAiEndpoint(activity));
        container.addView(openAiEndpointInput, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 40, 0, 0, 0, 12));

        // Meta AI (Model API / OpenAI-compatible Llama hosts)
        container.addView(createSectionHeader(activity, "3. Meta AI / Llama-compatible", 0xFF8B5CF6),
                LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 4, 0, 4));
        container.addView(createFieldLabel(activity, "Meta / Llama API Key"),
                LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        EditTextBoldCursor metaKeyInput = createSecretField(activity, "Meta Model API key", getMetaKey(activity));
        container.addView(metaKeyInput, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 40, 0, 0, 0, 6));
        container.addView(createFieldLabel(activity, "Meta Model ID"),
                LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        EditTextBoldCursor metaModelInput = createPlainField(activity, DEFAULT_META_MODEL, getMetaModel(activity));
        container.addView(metaModelInput, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 40, 0, 0, 0, 6));
        container.addView(createFieldLabel(activity, "Endpoint URL (Meta, Groq, Together, OpenRouter)"),
                LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        EditTextBoldCursor metaEndpointInput = createPlainField(activity, DEFAULT_META_ENDPOINT, getMetaEndpoint(activity));
        container.addView(metaEndpointInput, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 40, 0, 0, 0, 4));

        ScrollView scrollView = new ScrollView(activity);
        scrollView.addView(container);

        AlertDialog.Builder builder = new AlertDialog.Builder(activity);
        builder.setTitle("AI API Keys (Gemini · OpenAI · Meta)");
        builder.setView(scrollView);
        builder.setPositiveButton("Save", (dialog, which) -> {
            saveAiSettings(
                    activity,
                    geminiKeyInput.getText().toString(),
                    geminiModelInput.getText().toString(),
                    openAiKeyInput.getText().toString(),
                    openAiEndpointInput.getText().toString(),
                    openAiModelInput.getText().toString(),
                    metaKeyInput.getText().toString(),
                    metaEndpointInput.getText().toString(),
                    metaModelInput.getText().toString()
            );
            int count = countConfiguredAiProviders(activity);
            Toast.makeText(activity, "Saved! " + count + "/3 AI providers configured.", Toast.LENGTH_SHORT).show();
            if (onSaved != null) {
                onSaved.run();
            }
        });
        builder.setNeutralButton("TG API", (dialog, which) -> showApiCredentialsDialog(fragment, null));
        builder.setNegativeButton("Cancel", null);
        fragment.showDialog(builder.create());
    }

    private static TextView createSectionHeader(Context context, String title, int color) {
        TextView tv = new TextView(context);
        tv.setText(title);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        tv.setTypeface(AndroidUtilities.bold());
        tv.setTextColor(color);
        return tv;
    }

    private static TextView createFieldLabel(Context context, String label) {
        TextView tv = new TextView(context);
        tv.setText(label);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11.5f);
        tv.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        return tv;
    }

    private static EditTextBoldCursor createSecretField(Context context, String hint, String value) {
        EditTextBoldCursor et = createInputField(context, hint,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        if (!TextUtils.isEmpty(value)) {
            et.setText(value);
        }
        return et;
    }

    private static EditTextBoldCursor createPlainField(Context context, String hint, String value) {
        EditTextBoldCursor et = createInputField(context, hint,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        if (!TextUtils.isEmpty(value)) {
            et.setText(value);
        }
        return et;
    }

    private static EditTextBoldCursor createInputField(Context context, String hint, int inputType) {
        EditTextBoldCursor et = new EditTextBoldCursor(context);
        et.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        et.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        et.setHintTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteHintText));
        et.setCursorColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        et.setHint(hint);
        et.setSingleLine(true);
        et.setInputType(inputType);
        et.setGravity(Gravity.CENTER_VERTICAL | Gravity.LEFT);
        et.setBackgroundDrawable(Theme.createEditTextDrawable(context, false));
        return et;
    }

    // ---- Hide Personal Chats (DMs) ----

    public static boolean isHidePersonalChats(Context context) {
        SharedPreferences prefs = getPrefs(context);
        return prefs != null && prefs.getBoolean(KEY_HIDE_PERSONAL_CHATS, false);
    }

    public static void setHidePersonalChats(Context context, boolean hide) {
        SharedPreferences prefs = getPrefs(context);
        if (prefs != null) {
            prefs.edit().putBoolean(KEY_HIDE_PERSONAL_CHATS, hide).apply();
        }
        try {
            org.telegram.messenger.NotificationCenter.getInstance(UserConfig.selectedAccount)
                    .postNotificationName(org.telegram.messenger.NotificationCenter.dialogsNeedReload);
        } catch (Throwable ignored) {
        }
    }

    // ---- Strict Auto Cache Limit ----

    public static int getCacheLimitMb(Context context) {
        SharedPreferences prefs = getPrefs(context);
        return prefs != null ? prefs.getInt(KEY_CACHE_LIMIT_MB, DEFAULT_CACHE_LIMIT_MB) : DEFAULT_CACHE_LIMIT_MB;
    }

    public static void setCacheLimitMb(Context context, int limitMb) {
        SharedPreferences prefs = getPrefs(context);
        if (prefs != null) {
            prefs.edit().putInt(KEY_CACHE_LIMIT_MB, Math.max(0, limitMb)).apply();
        }
        QuizGramCacheManager.enforceLimitAsync(context);
    }

    public static void showCacheLimitDialog(BaseFragment fragment, Runnable onChanged) {
        if (fragment == null) return;
        Activity activity = fragment.getParentActivity();
        if (activity == null) return;

        final int[] limits = {100, 200, 300, 400, 500, 0};
        final int current = getCacheLimitMb(activity);
        final CharSequence[] labels = new CharSequence[limits.length];
        for (int i = 0; i < limits.length; i++) {
            String base = limits[i] == 0 ? "No Limit (Off)" : limits[i] + " MB max (Auto-clean)";
            labels[i] = (limits[i] == current) ? "✓  " + base : "    " + base;
        }

        AlertDialog.Builder builder = new AlertDialog.Builder(activity);
        builder.setTitle("Auto Cache Limit");
        builder.setItems(labels, (dialog, which) -> {
            setCacheLimitMb(activity, limits[which]);
            String msg = limits[which] == 0
                    ? "Auto cache limit turned off"
                    : "Cache locked to " + limits[which] + " MB max — cleaning now...";
            Toast.makeText(activity, msg, Toast.LENGTH_SHORT).show();
            if (onChanged != null) {
                onChanged.run();
            }
        });
        builder.setNeutralButton("Clean Now", (dialog, which) -> {
            Toast.makeText(activity, "Cleaning cache...", Toast.LENGTH_SHORT).show();
            QuizGramCacheManager.cleanNowAsync(activity, () -> {
                Toast.makeText(activity, "Cache cleaned! " + QuizGramCacheManager.getCacheStatusLabel(activity), Toast.LENGTH_SHORT).show();
                if (onChanged != null) {
                    onChanged.run();
                }
            });
        });
        builder.setNegativeButton("Cancel", null);
        fragment.showDialog(builder.create());
    }

    // ---- High Refresh Rate (up to 144 Hz) & Battery Saver ----

    private static final String KEY_BATTERY_SAVER = "qg_battery_saver";
    private static volatile boolean forceHighHzLoaded = false;
    private static volatile boolean forceHighHzCached = true;
    private static volatile boolean batterySaverLoaded = false;
    private static volatile boolean batterySaverCached = true;

    public static boolean isBatterySaver(Context context) {
        if (!batterySaverLoaded) {
            SharedPreferences prefs = getPrefs(context);
            if (prefs != null) {
                batterySaverCached = prefs.getBoolean(KEY_BATTERY_SAVER, true);
                batterySaverLoaded = true;
            }
        }
        return batterySaverCached;
    }

    public static void setBatterySaver(Context context, boolean enable) {
        batterySaverCached = enable;
        batterySaverLoaded = true;
        SharedPreferences prefs = getPrefs(context);
        if (prefs != null) {
            prefs.edit().putBoolean(KEY_BATTERY_SAVER, enable).apply();
        }
    }

    public static boolean isForce120Fps(Context context) {
        if (!forceHighHzLoaded) {
            SharedPreferences prefs = getPrefs(context);
            if (prefs != null) {
                forceHighHzCached = prefs.getBoolean(KEY_FORCE_120_FPS, true);
                forceHighHzLoaded = true;
            }
        }
        return forceHighHzCached;
    }

    public static void setForce120Fps(Context context, boolean enable) {
        forceHighHzCached = enable;
        forceHighHzLoaded = true;
        SharedPreferences prefs = getPrefs(context);
        if (prefs != null) {
            prefs.edit().putBoolean(KEY_FORCE_120_FPS, enable).apply();
        }
        if (context instanceof Activity) {
            applyHighRefreshRate((Activity) context);
        }
    }

    public static void applyHighRefreshRate(Activity activity) {
        if (activity == null || activity.getWindow() == null) {
            return;
        }
        try {
            android.view.Window window = activity.getWindow();
            android.view.WindowManager.LayoutParams lp = window.getAttributes();
            if (!isForce120Fps(activity)) {
                if (lp.preferredDisplayModeId != 0 || lp.preferredRefreshRate != 0f) {
                    lp.preferredDisplayModeId = 0;
                    lp.preferredRefreshRate = 0f;
                    window.setAttributes(lp);
                }
                return;
            }
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
                android.view.Display display = null;
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                    display = activity.getDisplay();
                }
                if (display == null) {
                    display = activity.getWindowManager().getDefaultDisplay();
                }
                if (display != null) {
                    android.view.Display.Mode currentMode = display.getMode();
                    android.view.Display.Mode[] modes = display.getSupportedModes();
                    android.view.Display.Mode bestMode = currentMode;
                    for (android.view.Display.Mode mode : modes) {
                        boolean sameRes = Math.abs(mode.getPhysicalWidth() - currentMode.getPhysicalWidth()) <= 4
                                && Math.abs(mode.getPhysicalHeight() - currentMode.getPhysicalHeight()) <= 4;
                        if (sameRes && mode.getRefreshRate() > bestMode.getRefreshRate()) {
                            bestMode = mode;
                        }
                    }
                    // Fallback: if no mode matched exact width/height, pick highest refresh rate available (e.g. 144Hz mode)
                    if (bestMode.getRefreshRate() < 120f) {
                        for (android.view.Display.Mode mode : modes) {
                            if (mode.getRefreshRate() > bestMode.getRefreshRate()) {
                                bestMode = mode;
                            }
                        }
                    }
                    if (bestMode != null && bestMode.getRefreshRate() >= 60f) {
                        int targetId = bestMode.getModeId();
                        float targetHz = bestMode.getRefreshRate();
                        if (lp.preferredDisplayModeId != targetId || Math.abs(lp.preferredRefreshRate - targetHz) > 0.5f) {
                            lp.preferredDisplayModeId = targetId;
                            lp.preferredRefreshRate = targetHz;
                            window.setAttributes(lp);
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    // ---- Editable Top Folder Tab Names ----

    public static String getCustomTabTitle(Context context, int stableId, String defaultTitle) {
        SharedPreferences prefs = getPrefs(context);
        if (prefs == null) {
            return defaultTitle;
        }
        String custom = prefs.getString(KEY_TAB_TITLE_PREFIX + stableId, null);
        if (custom != null && !custom.trim().isEmpty()) {
            return custom.trim();
        }
        return defaultTitle;
    }

    public static void setCustomTabTitle(Context context, int stableId, String title) {
        SharedPreferences prefs = getPrefs(context);
        if (prefs == null) {
            return;
        }
        String trimmed = title != null ? title.trim() : "";
        if (trimmed.isEmpty()) {
            prefs.edit().remove(KEY_TAB_TITLE_PREFIX + stableId).apply();
        } else {
            prefs.edit().putString(KEY_TAB_TITLE_PREFIX + stableId, trimmed).apply();
        }
        try {
            org.telegram.messenger.NotificationCenter.getInstance(UserConfig.selectedAccount)
                    .postNotificationName(org.telegram.messenger.NotificationCenter.dialogFiltersUpdated);
        } catch (Throwable ignored) {
        }
    }

    public static void showRenameTabDialog(BaseFragment fragment, int stableId, String defaultTitle, Runnable onSaved) {
        if (fragment == null) return;
        Activity activity = fragment.getParentActivity();
        if (activity == null) return;

        LinearLayout container = new LinearLayout(activity);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(AndroidUtilities.dp(24), AndroidUtilities.dp(10), AndroidUtilities.dp(24), AndroidUtilities.dp(6));

        TextView note = new TextView(activity);
        note.setText("Enter a custom name for this top folder tab. Leave empty or tap Reset to restore the default name.");
        note.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f);
        note.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        container.addView(note, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));

        String currentLabel = getCustomTabTitle(activity, stableId, defaultTitle);
        EditTextBoldCursor input = createPlainField(activity, defaultTitle != null ? defaultTitle : "Tab name", currentLabel);
        container.addView(input, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 42));

        AlertDialog.Builder builder = new AlertDialog.Builder(activity);
        builder.setTitle("Rename Folder Tab");
        builder.setView(container);
        builder.setPositiveButton("Save", (dialog, which) -> {
            setCustomTabTitle(activity, stableId, input.getText().toString());
            Toast.makeText(activity, "Tab updated!", Toast.LENGTH_SHORT).show();
            if (onSaved != null) {
                onSaved.run();
            }
        });
        builder.setNeutralButton("Reset", (dialog, which) -> {
            setCustomTabTitle(activity, stableId, "");
            Toast.makeText(activity, "Tab name reset to default.", Toast.LENGTH_SHORT).show();
            if (onSaved != null) {
                onSaved.run();
            }
        });
        builder.setNegativeButton("Cancel", null);
        fragment.showDialog(builder.create());
    }

    public static void showFolderTabsPickerDialog(BaseFragment fragment, Runnable onSaved) {
        if (fragment == null) return;
        Activity activity = fragment.getParentActivity();
        if (activity == null) return;

        java.util.ArrayList<org.telegram.messenger.MessagesController.DialogFilter> filters =
                org.telegram.messenger.MessagesController.getInstance(UserConfig.selectedAccount).getDialogFilters();
        if (filters == null || filters.isEmpty()) {
            Toast.makeText(activity, "No folders found yet.", Toast.LENGTH_SHORT).show();
            return;
        }

        final int count = filters.size();
        final CharSequence[] labels = new CharSequence[count];
        final int[] stableIds = new int[count];
        final String[] defaults = new String[count];
        for (int i = 0; i < count; i++) {
            org.telegram.messenger.MessagesController.DialogFilter f = filters.get(i);
            boolean isDefault = f.isDefault();
            int sid = isDefault ? 0 : f.localId;
            String defName = isDefault
                    ? org.telegram.messenger.LocaleController.getString(org.telegram.messenger.R.string.FilterAllChats)
                    : f.name;
            stableIds[i] = sid;
            defaults[i] = defName;
            String shown = getCustomTabTitle(activity, sid, defName);
            labels[i] = shown.equals(defName) ? defName : (shown + "  (" + defName + ")");
        }

        AlertDialog.Builder builder = new AlertDialog.Builder(activity);
        builder.setTitle("Rename Top Folder Tabs");
        builder.setItems(labels, (dialog, which) ->
                showRenameTabDialog(fragment, stableIds[which], defaults[which], onSaved));
        builder.setNegativeButton("Close", null);
        fragment.showDialog(builder.create());
    }

    // ---- Customizable Bottom Tab Bar (Show/Hide & Reorder ANY tab) ----
    private static final String KEY_BOTTOM_TABS_ORDER = "bottom_tabs_order";
    private static final String KEY_BOTTOM_TABS_HIDDEN = "bottom_tabs_hidden";
    public static final int[] DEFAULT_BOTTOM_TABS_ORDER = {1, 0, 2, 3, 4, 6, 7, 5}; // News, Chats, Contacts, Settings, Calls, AI, BPSC, Profile

    public static String getBottomTabName(int index) {
        switch (index) {
            case 0: return "Chats";
            case 1: return "News";
            case 2: return "Contacts";
            case 3: return "Settings";
            case 4: return "Calls";
            case 5: return "Profile";
            case 6: return "AI";
            case 7: return "BPSC";
            default: return "Tab " + index;
        }
    }

    public static int[] getBottomTabsOrder(Context ctx) {
        if (ctx == null) return DEFAULT_BOTTOM_TABS_ORDER.clone();
        String raw = getPrefs(ctx).getString(KEY_BOTTOM_TABS_ORDER, "");
        if (raw == null || raw.trim().isEmpty()) {
            return DEFAULT_BOTTOM_TABS_ORDER.clone();
        }
        java.util.ArrayList<Integer> list = new java.util.ArrayList<>();
        for (String part : raw.split(",")) {
            try {
                int v = Integer.parseInt(part.trim());
                if (v >= 0 && v <= 7 && !list.contains(v)) {
                    list.add(v);
                }
            } catch (Throwable ignored) {
            }
        }
        for (int def : DEFAULT_BOTTOM_TABS_ORDER) {
            if (!list.contains(def)) {
                list.add(def);
            }
        }
        int[] out = new int[list.size()];
        for (int i = 0; i < list.size(); i++) out[i] = list.get(i);
        return out;
    }

    public static void setBottomTabsOrder(Context ctx, int[] order) {
        if (ctx == null || order == null) return;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < order.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(order[i]);
        }
        getPrefs(ctx).edit().putString(KEY_BOTTOM_TABS_ORDER, sb.toString()).apply();
    }

    public static boolean isBottomTabHidden(Context ctx, int index) {
        if (ctx == null || index == 0) return false; // Always keep Chats visible
        String raw = getPrefs(ctx).getString(KEY_BOTTOM_TABS_HIDDEN, "");
        if (raw == null || raw.isEmpty()) return false;
        for (String part : raw.split(",")) {
            if (part.trim().equals(String.valueOf(index))) {
                return true;
            }
        }
        return false;
    }

    public static void setBottomTabHidden(Context ctx, int index, boolean hidden) {
        if (ctx == null || index == 0) return;
        java.util.LinkedHashSet<Integer> set = new java.util.LinkedHashSet<>();
        String raw = getPrefs(ctx).getString(KEY_BOTTOM_TABS_HIDDEN, "");
        if (raw != null && !raw.isEmpty()) {
            for (String part : raw.split(",")) {
                try {
                    int v = Integer.parseInt(part.trim());
                    if (v != 0) set.add(v);
                } catch (Throwable ignored) {
                }
            }
        }
        if (hidden) set.add(index);
        else set.remove(index);
        StringBuilder sb = new StringBuilder();
        for (int v : set) {
            if (sb.length() > 0) sb.append(',');
            sb.append(v);
        }
        getPrefs(ctx).edit().putString(KEY_BOTTOM_TABS_HIDDEN, sb.toString()).apply();
    }

    public static void resetBottomTabs(Context ctx) {
        if (ctx == null) return;
        getPrefs(ctx).edit()
                .remove(KEY_BOTTOM_TABS_ORDER)
                .remove(KEY_BOTTOM_TABS_HIDDEN)
                .apply();
    }

    public static void showBottomTabsEditorDialog(BaseFragment fragment, Runnable onSaved) {
        if (fragment == null) return;
        Activity activity = fragment.getParentActivity();
        if (activity == null) return;

        final java.util.ArrayList<Integer> order = new java.util.ArrayList<>();
        for (int v : getBottomTabsOrder(activity)) order.add(v);

        android.widget.ScrollView scroll = new android.widget.ScrollView(activity);
        LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(AndroidUtilities.dp(16), AndroidUtilities.dp(8), AndroidUtilities.dp(16), AndroidUtilities.dp(8));
        scroll.addView(list);

        final Runnable[] renderRef = new Runnable[1];
        renderRef[0] = () -> {
            list.removeAllViews();
            android.widget.TextView hint = new android.widget.TextView(activity);
            hint.setText("Tap name to Show/Hide · Use ▲ ▼ to reorder Left ↔ Right");
            hint.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f);
            hint.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
            hint.setPadding(AndroidUtilities.dp(4), 0, AndroidUtilities.dp(4), AndroidUtilities.dp(8));
            list.addView(hint);

            for (int i = 0; i < order.size(); i++) {
                final int pos = i;
                final int tabId = order.get(i);
                final boolean hidden = isBottomTabHidden(activity, tabId);
                final boolean locked = (tabId == 0);

                LinearLayout row = new LinearLayout(activity);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(android.view.Gravity.CENTER_VERTICAL);
                row.setPadding(AndroidUtilities.dp(10), AndroidUtilities.dp(8), AndroidUtilities.dp(6), AndroidUtilities.dp(8));
                row.setBackground(Theme.createRoundRectDrawable(AndroidUtilities.dp(10),
                        hidden ? Theme.getColor(Theme.key_windowBackgroundGray) : Theme.multAlpha(Theme.getColor(Theme.key_featuredStickers_addButton), 0.10f)));

                android.widget.TextView title = new android.widget.TextView(activity);
                String statusIcon = locked ? "🔒 " : (hidden ? "○ " : "✓ ");
                title.setText(statusIcon + getBottomTabName(tabId) + (hidden ? " (Hidden)" : ""));
                title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f);
                title.setTypeface(AndroidUtilities.bold());
                title.setTextColor(hidden ? Theme.getColor(Theme.key_windowBackgroundWhiteGrayText) : Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
                if (!locked) {
                    title.setOnClickListener(v -> {
                        setBottomTabHidden(activity, tabId, !hidden);
                        renderRef[0].run();
                    });
                }
                row.addView(title, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));

                android.widget.TextView up = new android.widget.TextView(activity);
                up.setText("▲");
                up.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f);
                up.setPadding(AndroidUtilities.dp(10), AndroidUtilities.dp(4), AndroidUtilities.dp(10), AndroidUtilities.dp(4));
                up.setTextColor(pos > 0 ? Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4) : Theme.getColor(Theme.key_divider));
                if (pos > 0) {
                    up.setOnClickListener(v -> {
                        java.util.Collections.swap(order, pos, pos - 1);
                        renderRef[0].run();
                    });
                }
                row.addView(up);

                android.widget.TextView down = new android.widget.TextView(activity);
                down.setText("▼");
                down.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f);
                down.setPadding(AndroidUtilities.dp(10), AndroidUtilities.dp(4), AndroidUtilities.dp(8), AndroidUtilities.dp(4));
                down.setTextColor(pos < order.size() - 1 ? Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4) : Theme.getColor(Theme.key_divider));
                if (pos < order.size() - 1) {
                    down.setOnClickListener(v -> {
                        java.util.Collections.swap(order, pos, pos + 1);
                        renderRef[0].run();
                    });
                }
                row.addView(down);

                list.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 6));
            }
        };
        renderRef[0].run();

        AlertDialog.Builder builder = new AlertDialog.Builder(activity);
        builder.setTitle("Edit Bottom Tabs");
        builder.setView(scroll);
        builder.setPositiveButton("Apply", (d, w) -> {
            int[] arr = new int[order.size()];
            for (int i = 0; i < order.size(); i++) arr[i] = order.get(i);
            setBottomTabsOrder(activity, arr);
            org.telegram.ui.MainTabsActivity.applyCustomBottomTabsNow();
            if (onSaved != null) onSaved.run();
            Toast.makeText(activity, "Bottom tabs updated ✓", Toast.LENGTH_SHORT).show();
        });
        builder.setNeutralButton("Reset", (d, w) -> {
            resetBottomTabs(activity);
            org.telegram.ui.MainTabsActivity.applyCustomBottomTabsNow();
            if (onSaved != null) onSaved.run();
            Toast.makeText(activity, "Bottom tabs reset to default", Toast.LENGTH_SHORT).show();
        });
        builder.setNegativeButton("Cancel", null);
        fragment.showDialog(builder.create());
    }
}
