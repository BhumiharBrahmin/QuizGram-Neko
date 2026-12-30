package tw.nekomimi.nekogram.quizgram;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.EditTextBoldCursor;
import org.telegram.ui.Components.LayoutHelper;

import java.util.ArrayList;
import java.util.UUID;

/**
 * Custom AI Engines Manager for QuizGram.
 * Gemini is ALWAYS primary (default ON), and the user can add, toggle ON/OFF,
 * or remove ANY OpenAI-compatible AI engine (Groq, OpenRouter, DeepSeek, Together,
 * Mistral, local Ollama, etc.).
 */
public final class QuizGramAiEngines {

    private static final String PREFS = "quizgram_ai_engines";
    private static final String KEY_GEMINI_ENABLED = "gemini_enabled";
    private static final String KEY_OPENAI_ENABLED = "openai_enabled";
    private static final String KEY_META_ENABLED = "meta_enabled";
    private static final String KEY_CUSTOM_LIST = "custom_engines_json";

    public static final class Engine {
        public final String id;
        public final String name;
        public final String endpoint;
        public final String model;
        public final String apiKey;
        public boolean enabled;

        public Engine(String id, String name, String endpoint, String model, String apiKey, boolean enabled) {
            this.id = id;
            this.name = name;
            this.endpoint = endpoint;
            this.model = model;
            this.apiKey = apiKey;
            this.enabled = enabled;
        }
    }

    private QuizGramAiEngines() {
    }

    private static SharedPreferences prefs(Context ctx) {
        Context c = ctx != null ? ctx : ApplicationLoader.applicationContext;
        if (c == null) return null;
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static boolean isGeminiEnabled(Context ctx) {
        SharedPreferences p = prefs(ctx);
        return p == null || p.getBoolean(KEY_GEMINI_ENABLED, true);
    }

    public static void setGeminiEnabled(Context ctx, boolean on) {
        SharedPreferences p = prefs(ctx);
        if (p != null) p.edit().putBoolean(KEY_GEMINI_ENABLED, on).apply();
    }

    public static boolean isOpenAiEnabled(Context ctx) {
        SharedPreferences p = prefs(ctx);
        return p == null || p.getBoolean(KEY_OPENAI_ENABLED, true);
    }

    public static void setOpenAiEnabled(Context ctx, boolean on) {
        SharedPreferences p = prefs(ctx);
        if (p != null) p.edit().putBoolean(KEY_OPENAI_ENABLED, on).apply();
    }

    public static boolean isMetaEnabled(Context ctx) {
        SharedPreferences p = prefs(ctx);
        return p == null || p.getBoolean(KEY_META_ENABLED, true);
    }

    public static void setMetaEnabled(Context ctx, boolean on) {
        SharedPreferences p = prefs(ctx);
        if (p != null) p.edit().putBoolean(KEY_META_ENABLED, on).apply();
    }

    public static ArrayList<Engine> getCustomEngines(Context ctx) {
        ArrayList<Engine> list = new ArrayList<>();
        SharedPreferences p = prefs(ctx);
        if (p == null) return list;
        try {
            JSONArray arr = new JSONArray(p.getString(KEY_CUSTOM_LIST, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                list.add(new Engine(
                        o.optString("id", UUID.randomUUID().toString()),
                        o.optString("name", "Custom AI"),
                        o.optString("endpoint", ""),
                        o.optString("model", ""),
                        o.optString("key", ""),
                        o.optBoolean("enabled", true)
                ));
            }
        } catch (Throwable ignored) {
        }
        return list;
    }

    public static void saveCustomEngines(Context ctx, ArrayList<Engine> list) {
        SharedPreferences p = prefs(ctx);
        if (p == null) return;
        try {
            JSONArray arr = new JSONArray();
            for (Engine e : list) {
                JSONObject o = new JSONObject();
                o.put("id", e.id);
                o.put("name", e.name);
                o.put("endpoint", e.endpoint);
                o.put("model", e.model);
                o.put("key", e.apiKey);
                o.put("enabled", e.enabled);
                arr.put(o);
            }
            p.edit().putString(KEY_CUSTOM_LIST, arr.toString()).apply();
        } catch (Throwable ignored) {
        }
    }

    public static int countEnabledWithKeys(Context ctx) {
        int count = 0;
        if (isGeminiEnabled(ctx) && !TextUtils.isEmpty(QuizGramConfig.getGeminiKey(ctx))) count++;
        if (isOpenAiEnabled(ctx) && !TextUtils.isEmpty(QuizGramConfig.getOpenAiKey(ctx))) count++;
        if (isMetaEnabled(ctx) && !TextUtils.isEmpty(QuizGramConfig.getMetaKey(ctx))) count++;
        for (Engine e : getCustomEngines(ctx)) {
            if (e.enabled && !TextUtils.isEmpty(e.apiKey) && !TextUtils.isEmpty(e.endpoint)) count++;
        }
        return count;
    }

    public static String getEnginesSummary(Context ctx) {
        ArrayList<Engine> custom = getCustomEngines(ctx);
        int active = countEnabledWithKeys(ctx);
        return "Gemini Primary · " + active + " active · " + custom.size() + " custom";
    }

    public static void showEnginesManagerDialog(BaseFragment fragment, Runnable onChanged) {
        if (fragment == null) return;
        Activity activity = fragment.getParentActivity();
        if (activity == null) return;

        final ArrayList<Engine> custom = getCustomEngines(activity);
        ArrayList<CharSequence> labels = new ArrayList<>();
        labels.add(badge(isGeminiEnabled(activity)) + "  1. Gemini (Primary) · " + QuizGramConfig.getGeminiModel(activity));
        labels.add(badge(isOpenAiEnabled(activity)) + "  2. OpenAI · " + QuizGramConfig.getOpenAiModel(activity));
        labels.add(badge(isMetaEnabled(activity)) + "  3. Meta AI · " + QuizGramConfig.getMetaModel(activity));
        for (Engine e : custom) {
            labels.add(badge(e.enabled) + "  " + e.name + " · " + e.model + " (tap toggle)");
        }
        labels.add("➕  Add Custom AI Engine (Groq, DeepSeek, OpenRouter, etc.)");
        labels.add("🔑  Edit Gemini / OpenAI / Meta Keys & Models");

        AlertDialog.Builder builder = new AlertDialog.Builder(activity);
        builder.setTitle("AI Engines Manager · Gemini Primary");
        builder.setItems(labels.toArray(new CharSequence[0]), (d, which) -> {
            if (which == 0) {
                setGeminiEnabled(activity, !isGeminiEnabled(activity));
            } else if (which == 1) {
                setOpenAiEnabled(activity, !isOpenAiEnabled(activity));
            } else if (which == 2) {
                setMetaEnabled(activity, !isMetaEnabled(activity));
            } else if (which < 3 + custom.size()) {
                int idx = which - 3;
                Engine target = custom.get(idx);
                showSingleCustomEngineDialog(fragment, custom, target, onChanged);
                return;
            } else if (which == 3 + custom.size()) {
                showPresetPickerDialog(fragment, custom, onChanged);
                return;
            } else {
                QuizGramConfig.showAiKeysDialog(fragment, onChanged);
                return;
            }
            if (onChanged != null) onChanged.run();
            showEnginesManagerDialog(fragment, onChanged);
        });
        builder.setPositiveButton("Done", null);
        fragment.showDialog(builder.create());
    }

    private static void showSingleCustomEngineDialog(BaseFragment fragment, ArrayList<Engine> list, Engine engine, Runnable onChanged) {
        Activity activity = fragment.getParentActivity();
        if (activity == null) return;
        CharSequence[] opts = {
                engine.enabled ? "Turn OFF " + engine.name : "Turn ON " + engine.name,
                "Edit Details",
                "Delete " + engine.name
        };
        new AlertDialog.Builder(activity)
                .setTitle(engine.name + " (" + engine.model + ")")
                .setItems(opts, (d, w) -> {
                    if (w == 0) {
                        engine.enabled = !engine.enabled;
                        saveCustomEngines(activity, list);
                        if (onChanged != null) onChanged.run();
                        showEnginesManagerDialog(fragment, onChanged);
                    } else if (w == 1) {
                        showAddEditCustomDialog(fragment, list, engine, engine.name, engine.endpoint, engine.model, onChanged);
                    } else {
                        list.remove(engine);
                        saveCustomEngines(activity, list);
                        Toast.makeText(activity, engine.name + " removed.", Toast.LENGTH_SHORT).show();
                        if (onChanged != null) onChanged.run();
                        showEnginesManagerDialog(fragment, onChanged);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static void showPresetPickerDialog(BaseFragment fragment, ArrayList<Engine> list, Runnable onChanged) {
        Activity activity = fragment.getParentActivity();
        if (activity == null) return;
        String[][] presets = {
                {"Groq (Fast Llama 3.3)", "https://api.groq.com/openai/v1/chat/completions", "llama-3.3-70b-versatile"},
                {"OpenRouter (Free/Any)", "https://openrouter.ai/api/v1/chat/completions", "meta-llama/llama-3.3-70b-instruct:free"},
                {"DeepSeek", "https://api.deepseek.com/v1/chat/completions", "deepseek-chat"},
                {"Together AI", "https://api.together.xyz/v1/chat/completions", "meta-llama/Llama-3.3-70B-Instruct-Turbo"},
                {"Mistral AI", "https://api.mistral.ai/v1/chat/completions", "mistral-small-latest"},
                {"Custom OpenAI-Compatible API", "https://", ""}
        };
        CharSequence[] names = new CharSequence[presets.length];
        for (int i = 0; i < presets.length; i++) names[i] = presets[i][0];

        new AlertDialog.Builder(activity)
                .setTitle("Choose AI Engine Preset")
                .setItems(names, (d, w) ->
                        showAddEditCustomDialog(fragment, list, null, presets[w][0], presets[w][1], presets[w][2], onChanged))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static void showAddEditCustomDialog(BaseFragment fragment, ArrayList<Engine> list, Engine existing,
                                                String defName, String defEndpoint, String defModel, Runnable onChanged) {
        Activity activity = fragment.getParentActivity();
        if (activity == null) return;

        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(AndroidUtilities.dp(22), AndroidUtilities.dp(10), AndroidUtilities.dp(22), AndroidUtilities.dp(6));

        box.addView(label(activity, "Engine Name"));
        EditTextBoldCursor nameIn = field(activity, "e.g. Groq", defName, false);
        box.addView(nameIn, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 40, 0, 0, 0, 8));

        box.addView(label(activity, "API Endpoint URL (OpenAI-compatible /chat/completions)"));
        EditTextBoldCursor urlIn = field(activity, "https://api.../v1/chat/completions", defEndpoint, false);
        box.addView(urlIn, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 40, 0, 0, 0, 8));

        box.addView(label(activity, "Model ID"));
        EditTextBoldCursor modelIn = field(activity, "e.g. llama-3.3-70b-versatile", defModel, false);
        box.addView(modelIn, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 40, 0, 0, 0, 8));

        box.addView(label(activity, "API Key (stored only on this phone)"));
        EditTextBoldCursor keyIn = field(activity, "sk-... / gsk_...", existing != null ? existing.apiKey : "", true);
        box.addView(keyIn, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 40, 0, 0, 0, 4));

        ScrollView scroll = new ScrollView(activity);
        scroll.addView(box);

        new AlertDialog.Builder(activity)
                .setTitle(existing != null ? "Edit AI Engine" : "Add Custom AI Engine")
                .setView(scroll)
                .setPositiveButton("Save", (d, w) -> {
                    String n = nameIn.getText().toString().trim();
                    String u = urlIn.getText().toString().trim();
                    String m = modelIn.getText().toString().trim();
                    String k = keyIn.getText().toString().trim();
                    if (n.isEmpty() || u.isEmpty() || m.isEmpty() || k.isEmpty()) {
                        Toast.makeText(activity, "Please fill all 4 fields.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (existing != null) {
                        int idx = list.indexOf(existing);
                        if (idx >= 0) {
                            list.set(idx, new Engine(existing.id, n, u, m, k, existing.enabled));
                        }
                    } else {
                        list.add(new Engine(UUID.randomUUID().toString(), n, u, m, k, true));
                    }
                    saveCustomEngines(activity, list);
                    Toast.makeText(activity, n + " saved & enabled!", Toast.LENGTH_SHORT).show();
                    if (onChanged != null) onChanged.run();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static TextView label(Context ctx, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11.5f);
        tv.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        return tv;
    }

    private static EditTextBoldCursor field(Context ctx, String hint, String value, boolean secret) {
        EditTextBoldCursor et = new EditTextBoldCursor(ctx);
        et.setHint(hint);
        if (!TextUtils.isEmpty(value)) et.setText(value);
        et.setSingleLine(true);
        et.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f);
        et.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        et.setHintTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteHintText));
        et.setCursorColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        et.setInputType(secret
                ? InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | InputType.TYPE_TEXT_VARIATION_PASSWORD
                : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        et.setBackgroundDrawable(Theme.createEditTextDrawable(ctx, false));
        return et;
    }

    private static String badge(boolean on) {
        return on ? "[ON ]" : "[OFF]";
    }
}
