package tw.nekomimi.nekogram.quizgram;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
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
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.EditTextBoldCursor;
import org.telegram.ui.Components.LayoutHelper;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Manual ON/OFF AI Auto-Reply for incoming personal DMs.
 * Features:
 * - Only replies when explicitly turned ON by Keshav
 * - Global briefing / instructions (tell AI what to say before leaving)
 * - Per-person custom rules (match by name/username -> custom tone/instructions)
 * - Optional time schedule (e.g. only between 22:00 and 07:00)
 * - "Talk Like Me" mode (reads a few recent outgoing messages in that chat to mirror Keshav's tone)
 * - Uses user's own locally stored Gemini / OpenAI / Meta API keys
 */
public final class QuizGramAutoReply {

    private static final String PREFS = "quizgram_auto_reply";
    private static final String KEY_ENABLED = "enabled";
    private static final String KEY_ONLY_OFFLINE = "only_offline";
    private static final String KEY_TALK_LIKE_ME = "talk_like_me";
    private static final String KEY_ADD_TAG = "add_ai_tag";
    private static final String KEY_COOLDOWN_MIN = "cooldown_minutes";
    private static final String KEY_PERSONA = "custom_persona";
    private static final String KEY_MOOD = "custom_mood";
    private static final String KEY_RULES_JSON = "contact_rules_json";
    private static final String KEY_CMD_MEMORY_JSON = "cmd_memory_json";
    private static final String KEY_CHAT_MEM_PREFIX = "chat_mem_";
    private static final String KEY_LONG_TERM_PROFILES_JSON = "long_term_profiles_json";
    private static final String KEY_GLOBAL_STYLE_JSON = "global_style_samples_json";
    private static final String KEY_START_HOUR = "schedule_start_hour"; // -1 = always while ON
    private static final String KEY_END_HOUR = "schedule_end_hour";
    private static final String KEY_LOG = "reply_log";

    private static final int MAX_MESSAGE_AGE_SECONDS = 180;
    private static final String DEFAULT_PERSONA =
            "You are replying on behalf of Keshav Singh. Reply briefly (1-2 short natural sentences) in the same language as the sender (Hindi, Hinglish, or English). "
            + "Let them know Keshav is busy/studying right now and will message personally soon.";

    private static final HashMap<Long, Long> lastReplyElapsedByDialog = new HashMap<>();
    private static final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "QuizGram-AutoReply");
        t.setDaemon(true);
        return t;
    });

    private QuizGramAutoReply() {
    }

    private static SharedPreferences getPrefs() {
        Context ctx = ApplicationLoader.applicationContext;
        if (ctx == null) return null;
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static boolean isEnabled() {
        SharedPreferences p = getPrefs();
        return p != null && p.getBoolean(KEY_ENABLED, false);
    }

    public static void setEnabled(boolean v) {
        SharedPreferences p = getPrefs();
        if (p != null) p.edit().putBoolean(KEY_ENABLED, v).apply();
    }

    public static boolean isOnlyWhenOffline() {
        SharedPreferences p = getPrefs();
        return p == null || p.getBoolean(KEY_ONLY_OFFLINE, true);
    }

    public static void setOnlyWhenOffline(boolean v) {
        SharedPreferences p = getPrefs();
        if (p != null) p.edit().putBoolean(KEY_ONLY_OFFLINE, v).apply();
    }

    public static boolean isTalkLikeMe() {
        SharedPreferences p = getPrefs();
        return p == null || p.getBoolean(KEY_TALK_LIKE_ME, true);
    }

    public static void setTalkLikeMe(boolean v) {
        SharedPreferences p = getPrefs();
        if (p != null) p.edit().putBoolean(KEY_TALK_LIKE_ME, v).apply();
    }

    public static boolean isAddTag() {
        SharedPreferences p = getPrefs();
        return p != null && p.getBoolean(KEY_ADD_TAG, false);
    }

    public static void setAddTag(boolean v) {
        SharedPreferences p = getPrefs();
        if (p != null) p.edit().putBoolean(KEY_ADD_TAG, v).apply();
    }

    public static int getCooldownMinutes() {
        SharedPreferences p = getPrefs();
        return p != null ? p.getInt(KEY_COOLDOWN_MIN, 5) : 5;
    }

    public static void setCooldownMinutes(int minutes) {
        SharedPreferences p = getPrefs();
        if (p != null) p.edit().putInt(KEY_COOLDOWN_MIN, Math.max(1, minutes)).apply();
    }

    public static int getStartHour() {
        SharedPreferences p = getPrefs();
        return p != null ? p.getInt(KEY_START_HOUR, -1) : -1;
    }

    public static int getEndHour() {
        SharedPreferences p = getPrefs();
        return p != null ? p.getInt(KEY_END_HOUR, -1) : -1;
    }

    public static void setSchedule(int startHour, int endHour) {
        SharedPreferences p = getPrefs();
        if (p != null) {
            p.edit()
                    .putInt(KEY_START_HOUR, startHour)
                    .putInt(KEY_END_HOUR, endHour)
                    .apply();
        }
    }

    public static String getScheduleLabel() {
        int s = getStartHour();
        int e = getEndHour();
        if (s < 0 || e < 0) return "Always while ON";
        return String.format(Locale.US, "%02d:00 → %02d:00", s, e);
    }

    private static boolean isInsideSchedule() {
        int s = getStartHour();
        int e = getEndHour();
        if (s < 0 || e < 0 || s == e) return true;
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        if (s < e) {
            return hour >= s && hour < e;
        }
        // Overnight window (e.g. 22:00 -> 07:00)
        return hour >= s || hour < e;
    }

    public static String getPersona() {
        SharedPreferences p = getPrefs();
        if (p == null) return DEFAULT_PERSONA;
        String val = p.getString(KEY_PERSONA, "");
        return TextUtils.isEmpty(val) ? DEFAULT_PERSONA : val;
    }

    public static void setPersona(String persona) {
        SharedPreferences p = getPrefs();
        if (p == null) return;
        p.edit().putString(KEY_PERSONA, persona == null ? "" : persona.trim()).apply();
    }

    public static String getMood() {
        SharedPreferences p = getPrefs();
        return p != null ? p.getString(KEY_MOOD, "calm, polite, natural") : "calm, polite, natural";
    }

    public static void setMood(String mood) {
        SharedPreferences p = getPrefs();
        if (p != null) p.edit().putString(KEY_MOOD, mood == null ? "" : mood.trim()).apply();
    }

    public static void addOrUpdateRule(String who, String rule) {
        SharedPreferences p = getPrefs();
        if (p == null || TextUtils.isEmpty(who) || TextUtils.isEmpty(rule)) return;
        String cleanWho = who.trim();
        String cleanRule = rule.trim();
        try {
            JSONArray arr = new JSONArray(p.getString(KEY_RULES_JSON, "[]"));
            boolean updated = false;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                if (o.optString("who", "").equalsIgnoreCase(cleanWho)) {
                    o.put("rule", cleanRule);
                    updated = true;
                    break;
                }
            }
            if (!updated) {
                JSONObject o = new JSONObject();
                o.put("who", cleanWho);
                o.put("rule", cleanRule);
                arr.put(o);
            }
            p.edit().putString(KEY_RULES_JSON, arr.toString()).apply();
        } catch (Throwable ignored) {
        }
    }

    public static void clearAllRules() {
        SharedPreferences p = getPrefs();
        if (p != null) p.edit().putString(KEY_RULES_JSON, "[]").apply();
    }

    public static String getRulesSummary() {
        try {
            SharedPreferences p = getPrefs();
            if (p == null) return "none";
            JSONArray arr = new JSONArray(p.getString(KEY_RULES_JSON, "[]"));
            if (arr.length() == 0) return "none";
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                if (sb.length() > 0) sb.append("; ");
                sb.append(o.optString("who", "")).append(" -> ").append(o.optString("rule", ""));
            }
            return sb.toString();
        } catch (Throwable t) {
            return "none";
        }
    }

    public static JSONArray getCommandMemory() {
        try {
            SharedPreferences p = getPrefs();
            if (p == null) return new JSONArray();
            return new JSONArray(p.getString(KEY_CMD_MEMORY_JSON, "[]"));
        } catch (Throwable t) {
            return new JSONArray();
        }
    }

    public static void appendCommandMemory(String role, String text) {
        SharedPreferences p = getPrefs();
        if (p == null || TextUtils.isEmpty(text)) return;
        try {
            JSONArray arr = getCommandMemory();
            JSONObject obj = new JSONObject();
            obj.put("r", role);
            obj.put("t", trim(text, 300));
            arr.put(obj);
            while (arr.length() > 40) {
                arr.remove(0);
            }
            p.edit().putString(KEY_CMD_MEMORY_JSON, arr.toString()).apply();
        } catch (Throwable ignored) {
        }
    }

    public static void clearCommandMemory() {
        SharedPreferences p = getPrefs();
        if (p != null) p.edit().putString(KEY_CMD_MEMORY_JSON, "[]").apply();
    }

    public static void clearAllLongTermMemory() {
        SharedPreferences p = getPrefs();
        if (p != null) {
            p.edit()
                    .remove(KEY_LONG_TERM_PROFILES_JSON)
                    .remove(KEY_GLOBAL_STYLE_JSON)
                    .apply();
        }
    }

    public static int getLongTermProfilesCount() {
        try {
            SharedPreferences p = getPrefs();
            if (p == null) return 0;
            return new JSONObject(p.getString(KEY_LONG_TERM_PROFILES_JSON, "{}")).length();
        } catch (Throwable t) {
            return 0;
        }
    }

    public static int getGlobalSamplesCount() {
        try {
            SharedPreferences p = getPrefs();
            if (p == null) return 0;
            return new JSONArray(p.getString(KEY_GLOBAL_STYLE_JSON, "[]")).length();
        } catch (Throwable t) {
            return 0;
        }
    }

    public static void observeOutgoingSample(long dialogId, String peerName, String text) {
        if (TextUtils.isEmpty(text)) return;
        String clean = trim(text, 140);
        if (clean.length() < 2 || clean.startsWith("🤖 [Auto-Reply]")) return;
        SharedPreferences p = getPrefs();
        if (p == null) return;
        try {
            // 1. Update per-person long-term samples (keep up to 20)
            JSONObject all = new JSONObject(p.getString(KEY_LONG_TERM_PROFILES_JSON, "{}"));
            String key = String.valueOf(dialogId);
            JSONObject prof = all.optJSONObject(key);
            if (prof == null) {
                prof = new JSONObject();
                prof.put("samples", new JSONArray());
            }
            if (!TextUtils.isEmpty(peerName)) {
                prof.put("name", peerName);
            }
            JSONArray samples = prof.optJSONArray("samples");
            if (samples == null) {
                samples = new JSONArray();
                prof.put("samples", samples);
            }
            samples.put(clean);
            while (samples.length() > 20) {
                samples.remove(0);
            }
            prof.put("updated", new SimpleDateFormat("dd MMM, hh:mm a", Locale.US).format(new Date()));
            all.put(key, prof);

            // Cap total stored profiles at 60 to stay lightweight
            if (all.length() > 60) {
                java.util.Iterator<String> it = all.keys();
                if (it.hasNext()) {
                    all.remove(it.next());
                }
            }

            // 2. Update global style samples (keep up to 30)
            JSONArray global = new JSONArray(p.getString(KEY_GLOBAL_STYLE_JSON, "[]"));
            global.put(clean);
            while (global.length() > 30) {
                global.remove(0);
            }

            p.edit()
                    .putString(KEY_LONG_TERM_PROFILES_JSON, all.toString())
                    .putString(KEY_GLOBAL_STYLE_JSON, global.toString())
                    .apply();
        } catch (Throwable ignored) {
        }
    }

    public static void saveLongTermNoteForPeer(long dialogId, String peerName, String note) {
        if (TextUtils.isEmpty(note)) return;
        SharedPreferences p = getPrefs();
        if (p == null) return;
        try {
            JSONObject all = new JSONObject(p.getString(KEY_LONG_TERM_PROFILES_JSON, "{}"));
            String key = String.valueOf(dialogId);
            JSONObject prof = all.optJSONObject(key);
            if (prof == null) prof = new JSONObject();
            if (!TextUtils.isEmpty(peerName)) prof.put("name", peerName);
            prof.put("notes", trim(note, 350));
            all.put(key, prof);
            p.edit().putString(KEY_LONG_TERM_PROFILES_JSON, all.toString()).apply();
        } catch (Throwable ignored) {
        }
    }

    private static String getLongTermProfileForPrompt(long dialogId) {
        SharedPreferences p = getPrefs();
        if (p == null) return "";
        StringBuilder sb = new StringBuilder();
        try {
            JSONObject all = new JSONObject(p.getString(KEY_LONG_TERM_PROFILES_JSON, "{}"));
            JSONObject prof = all.optJSONObject(String.valueOf(dialogId));
            if (prof != null) {
                String notes = prof.optString("notes", "");
                if (!notes.isEmpty()) {
                    sb.append("Relationship / learned context: ").append(notes).append('\n');
                }
                JSONArray samples = prof.optJSONArray("samples");
                if (samples != null && samples.length() > 0) {
                    sb.append("How Keshav usually talks to this person:\n");
                    int start = Math.max(0, samples.length() - 12);
                    for (int i = start; i < samples.length(); i++) {
                        sb.append("- ").append(samples.optString(i)).append('\n');
                    }
                }
            }
            if (sb.length() == 0) {
                JSONArray global = new JSONArray(p.getString(KEY_GLOBAL_STYLE_JSON, "[]"));
                if (global.length() > 0) {
                    sb.append("Keshav's general texting style:\n");
                    int start = Math.max(0, global.length() - 10);
                    for (int i = start; i < global.length(); i++) {
                        sb.append("- ").append(global.optString(i)).append('\n');
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return sb.toString();
    }

    public static int scanAllPersonalChats(int account) {
        MessagesController mc = MessagesController.getInstance(account);
        if (mc == null) return 0;
        long selfId = UserConfig.getInstance(account).getClientUserId();
        int learnedChats = 0;
        try {
            ArrayList<TLRPC.Dialog> dialogs = mc.getAllDialogs();
            if (dialogs == null) return 0;
            for (int i = 0; i < dialogs.size(); i++) {
                TLRPC.Dialog d = dialogs.get(i);
                if (d == null || !DialogObject.isUserDialog(d.id) || d.id == selfId) {
                    continue;
                }
                TLRPC.User u = mc.getUser(d.id);
                if (u == null || u.bot || u.self || u.deleted) {
                    continue;
                }
                String name = buildName(u);
                ArrayList<MessageObject> msgs = mc.dialogMessage.get(d.id);
                boolean hadAny = false;
                if (msgs != null && !msgs.isEmpty()) {
                    StringBuilder conv = new StringBuilder();
                    int limit = Math.min(msgs.size(), 25);
                    for (int j = limit - 1; j >= 0; j--) {
                        MessageObject m = msgs.get(j);
                        if (m == null || m.messageOwner == null) continue;
                        String t = m.messageOwner.message;
                        if (TextUtils.isEmpty(t) || t.trim().isEmpty()) continue;
                        if (m.isOut() || m.messageOwner.out) {
                            observeOutgoingSample(d.id, name, t);
                            conv.append("Me: ").append(trim(t, 120)).append('\n');
                        } else {
                            conv.append("Them: ").append(trim(t, 120)).append('\n');
                        }
                        hadAny = true;
                    }
                    if (conv.length() > 0) {
                        saveChatMemoryRaw(d.id, conv.toString());
                    }
                }
                if (hadAny) {
                    learnedChats++;
                }
            }
        } catch (Throwable ignored) {
        }
        return learnedChats;
    }

    private static void saveChatMemoryRaw(long dialogId, String text) {
        SharedPreferences p = getPrefs();
        if (p == null || TextUtils.isEmpty(text)) return;
        String next = text;
        if (next.length() > 2400) {
            next = next.substring(next.length() - 2400);
        }
        p.edit().putString(KEY_CHAT_MEM_PREFIX + dialogId, next).apply();
    }

    /**
     * Finds the actual cached personal chat lines matching a user query in the AI Command Panel.
     * Matches by person name (including Hindi/Unicode names) or returns a compact summary of
     * all learned chats when the user asks to read/analyze everything.
     */
    public static String getChatContextMatchingQuery(int account, String query) {
        String qLow = query != null ? query.toLowerCase(Locale.ROOT).trim() : "";
        SharedPreferences p = getPrefs();
        if (p == null) return "";

        StringBuilder sb = new StringBuilder();
        try {
            JSONObject all = new JSONObject(p.getString(KEY_LONG_TERM_PROFILES_JSON, "{}"));
            boolean matchedSpecific = false;

            java.util.Iterator<String> keys = all.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                JSONObject prof = all.optJSONObject(k);
                if (prof == null) continue;
                String name = prof.optString("name", "");
                if (name.isEmpty()) continue;

                // Strip decorative emojis/symbols for flexible Hindi/English name matching
                String strippedName = name.replaceAll("[^\\p{L}\\p{N}\\s]", "").trim().toLowerCase(Locale.ROOT);
                String strippedQuery = qLow.replaceAll("[^\\p{L}\\p{N}\\s]", "").trim();
                boolean hit = !strippedName.isEmpty() && strippedQuery.contains(strippedName);
                if (!hit && strippedName.length() >= 3) {
                    for (String part : strippedName.split("\\s+")) {
                        if (part.length() >= 3 && strippedQuery.contains(part)) {
                            hit = true;
                            break;
                        }
                    }
                }

                if (hit) {
                    matchedSpecific = true;
                    long did = Long.parseLong(k);
                    sb.append("=== CHAT WITH ").append(name).append(" ===\n");
                    String notes = prof.optString("notes", "");
                    if (!notes.isEmpty()) {
                        sb.append("Saved note: ").append(notes).append('\n');
                    }
                    String mem = getChatMemory(did);
                    if (!mem.isEmpty()) {
                        sb.append("Recent messages:\n").append(mem).append('\n');
                    }
                    JSONArray samples = prof.optJSONArray("samples");
                    if (samples != null && samples.length() > 0) {
                        sb.append("Keshav's outgoing style lines:\n");
                        int start = Math.max(0, samples.length() - 12);
                        for (int i = start; i < samples.length(); i++) {
                            sb.append("- ").append(samples.optString(i)).append('\n');
                        }
                    }
                    sb.append('\n');
                }
            }

            // If no specific person matched (or user asks about all chats), attach overview of all learned chats
            if (!matchedSpecific) {
                if (all.length() > 0) {
                    sb.append("=== ALL LEARNED PERSONAL CHATS ===\n");
                    java.util.Iterator<String> k2 = all.keys();
                    int shown = 0;
                    while (k2.hasNext() && shown < 10) {
                        String k = k2.next();
                        JSONObject prof = all.optJSONObject(k);
                        if (prof == null) continue;
                        String name = prof.optString("name", "Chat " + k);
                        long did = Long.parseLong(k);
                        sb.append("\n[").append(name).append("]\n");
                        String mem = getChatMemory(did);
                        if (!mem.isEmpty()) {
                            sb.append(mem.length() > 380 ? mem.substring(mem.length() - 380) : mem);
                        } else {
                            JSONArray s = prof.optJSONArray("samples");
                            if (s != null && s.length() > 0) {
                                sb.append("Me: ").append(s.optString(s.length() - 1)).append('\n');
                            }
                        }
                        shown++;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return sb.toString().trim();
    }

    public static String getAllLongTermMemoryText() {
        SharedPreferences p = getPrefs();
        if (p == null) return "No long-term memory yet.";
        StringBuilder sb = new StringBuilder();
        try {
            JSONObject all = new JSONObject(p.getString(KEY_LONG_TERM_PROFILES_JSON, "{}"));
            sb.append("People learned: ").append(all.length())
                    .append(" · Global style lines: ").append(getGlobalSamplesCount()).append("\n\n");
            java.util.Iterator<String> keys = all.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                JSONObject prof = all.optJSONObject(k);
                if (prof == null) continue;
                String name = prof.optString("name", "Chat " + k);
                JSONArray samples = prof.optJSONArray("samples");
                int sc = samples != null ? samples.length() : 0;
                sb.append("• ").append(name).append(" (").append(sc).append(" style lines)\n");
                String notes = prof.optString("notes", "");
                if (!notes.isEmpty()) {
                    sb.append("  Note: ").append(notes).append('\n');
                }
            }
        } catch (Throwable ignored) {
        }
        return sb.toString();
    }

    public static String getLiveStateSummaryForAi() {
        return "enabled=" + isEnabled()
                + ", talkLikeMe=" + isTalkLikeMe()
                + ", onlyWhenOffline=" + isOnlyWhenOffline()
                + ", addTag=" + isAddTag()
                + ", schedule=" + getScheduleLabel()
                + ", cooldownMin=" + getCooldownMinutes()
                + ", mood=\"" + getMood() + "\""
                + ", ghostMode=" + QuizGramPrivacy.isGhostMode()
                + ", longTermProfiles=" + getLongTermProfilesCount()
                + ", globalStyleLines=" + getGlobalSamplesCount()
                + ", persona=\"" + trim(getPersona(), 220) + "\""
                + ", rules=[" + getRulesSummary() + "]";
    }

    private static String getChatMemory(long dialogId) {
        SharedPreferences p = getPrefs();
        if (p == null) return "";
        return p.getString(KEY_CHAT_MEM_PREFIX + dialogId, "");
    }

    private static void appendChatMemory(long dialogId, String incoming, String reply) {
        SharedPreferences p = getPrefs();
        if (p == null) return;
        String prev = p.getString(KEY_CHAT_MEM_PREFIX + dialogId, "");
        String next = prev + "Them: " + trim(incoming, 120) + "\nMe: " + trim(reply, 140) + "\n";
        if (next.length() > 2400) {
            next = next.substring(next.length() - 2400);
        }
        p.edit().putString(KEY_CHAT_MEM_PREFIX + dialogId, next).apply();
    }

    public static int getRulesCount() {
        try {
            SharedPreferences p = getPrefs();
            if (p == null) return 0;
            return new JSONArray(p.getString(KEY_RULES_JSON, "[]")).length();
        } catch (Throwable t) {
            return 0;
        }
    }

    private static String findRuleForSender(String fullName, String username) {
        try {
            SharedPreferences p = getPrefs();
            if (p == null) return null;
            JSONArray arr = new JSONArray(p.getString(KEY_RULES_JSON, "[]"));
            String nLow = fullName != null ? fullName.toLowerCase(Locale.US) : "";
            String uLow = username != null ? username.toLowerCase(Locale.US) : "";
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                String target = o.optString("who", "").trim().toLowerCase(Locale.US);
                if (target.startsWith("@")) target = target.substring(1);
                if (target.isEmpty()) continue;
                if (nLow.contains(target) || (!uLow.isEmpty() && uLow.contains(target))) {
                    return o.optString("rule", "");
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    public static String getSummaryStatus() {
        if (!isEnabled()) {
            return "OFF · Rules: " + getRulesCount() + " · Tap to set up & enable";
        }
        String mode = isTalkLikeMe() ? "Talk Like Me" : "Assistant";
        return "ON · " + mode + " · " + getScheduleLabel() + " · Rules: " + getRulesCount();
    }

    public static void onNewMessages(MessagesController mc, int account, long dialogId, ArrayList<MessageObject> messages) {
        if (mc == null || messages == null || messages.isEmpty()) {
            return;
        }
        if (!DialogObject.isUserDialog(dialogId)) {
            return;
        }
        long selfId = UserConfig.getInstance(account).getClientUserId();
        if (dialogId == selfId) {
            return;
        }
        TLRPC.User sender = mc.getUser(dialogId);
        if (sender == null || sender.bot || sender.self || sender.deleted) {
            return;
        }

        // Long-term local style learning: silently remember how Keshav texts each person (<1ms local write, 0 network calls)
        final String peerName = buildName(sender);
        for (int i = 0; i < messages.size(); i++) {
            MessageObject m = messages.get(i);
            if (m != null && m.messageOwner != null && (m.isOut() || m.messageOwner.out)) {
                String outTxt = m.messageOwner.message;
                if (!TextUtils.isEmpty(outTxt)) {
                    observeOutgoingSample(dialogId, peerName, outTxt);
                }
            }
        }

        if (!isEnabled() || !isInsideSchedule()) {
            return;
        }

        boolean appInBackground = !ApplicationLoader.isScreenOn || ApplicationLoader.mainInterfacePaused;
        if (isOnlyWhenOffline() && !appInBackground && !QuizGramPrivacy.isKeepOffline()) {
            return;
        }

        int nowSec = ConnectionsManager.getInstance(account).getCurrentTime();
        MessageObject candidate = null;
        for (int i = messages.size() - 1; i >= 0; i--) {
            MessageObject m = messages.get(i);
            if (m == null || m.messageOwner == null || m.isOut() || m.messageOwner.out) {
                continue;
            }
            String text = m.messageOwner.message;
            if (TextUtils.isEmpty(text) || text.trim().isEmpty()) {
                continue;
            }
            if (nowSec > 0 && Math.abs(nowSec - m.messageOwner.date) > MAX_MESSAGE_AGE_SECONDS) {
                continue;
            }
            candidate = m;
            break;
        }
        if (candidate == null) {
            return;
        }

        long nowMs = System.currentTimeMillis();
        long cooldownMs = getCooldownMinutes() * 60L * 1000L;
        synchronized (lastReplyElapsedByDialog) {
            Long last = lastReplyElapsedByDialog.get(dialogId);
            if (last != null && (nowMs - last) < cooldownMs) {
                return;
            }
            lastReplyElapsedByDialog.put(dialogId, nowMs);
        }

        final String incomingText = candidate.messageOwner.message.trim();
        final String senderName = peerName;
        final String username = sender.username != null ? sender.username : "";
        final String contactRule = findRuleForSender(senderName, username);
        final String longTermProfile = isTalkLikeMe() ? getLongTermProfileForPrompt(dialogId) : "";
        final String styleSamples = isTalkLikeMe() ? collectMyStyleSamples(mc, dialogId) : "";
        final Context appCtx = ApplicationLoader.applicationContext;
        if (appCtx == null) {
            return;
        }

        final String chatMemory = getChatMemory(dialogId);
        final String currentMood = getMood();

        executor.execute(() -> {
            try {
                StringBuilder sys = new StringBuilder();
                sys.append(getPersona());
                if (!TextUtils.isEmpty(currentMood)) {
                    sys.append("\n\nEMOTIONAL TONE / MOOD: ").append(currentMood);
                }
                if (!TextUtils.isEmpty(contactRule)) {
                    sys.append("\n\nSPECIAL INSTRUCTION FOR ").append(senderName).append(": ").append(contactRule);
                }
                if (!TextUtils.isEmpty(longTermProfile)) {
                    sys.append("\n\nLONG-TERM PERSONAL MEMORY (match Keshav's exact bond, tone, humor & language mix with ").append(senderName).append("):\n")
                            .append(longTermProfile);
                } else if (!TextUtils.isEmpty(styleSamples)) {
                    sys.append("\n\nTALK LIKE KESHAV: Mimic Keshav's exact texting tone, sentence length, language mix, and warmth based on these recent messages Keshav sent to this person (do NOT repeat them verbatim, just match the style):\n")
                            .append(styleSamples);
                }
                if (!TextUtils.isEmpty(chatMemory)) {
                    sys.append("\n\nRECENT AUTO-REPLY MEMORY WITH ").append(senderName).append(" (keep continuity, do NOT repeat yourself):\n")
                            .append(chatMemory);
                }

                String prompt = "Incoming message from " + senderName + ":\n\"" + incomingText + "\"\n\nWrite the reply text ONLY (no quotes, no explanation):";
                String aiReply = QuizGramAiClient.askBestAvailableSync(appCtx, sys.toString(), prompt);
                if (TextUtils.isEmpty(aiReply)) {
                    return;
                }
                final String finalReply = isAddTag()
                        ? "🤖 [Auto-Reply] " + aiReply.trim()
                        : aiReply.trim();

                AndroidUtilities.runOnUIThread(() -> {
                    try {
                        SendMessagesHelper.SendMessageParams params = SendMessagesHelper.SendMessageParams.of(
                                finalReply, dialogId, null, null, null, false, null, null, null, true, 0, 0, null, false
                        );
                        SendMessagesHelper.getInstance(account).sendMessage(params);
                        appendChatMemory(dialogId, incomingText, finalReply);
                        appendLog(senderName, incomingText, finalReply);
                    } catch (Throwable ignored) {
                    }
                });
            } catch (Throwable ignored) {
            }
        });
    }

    private static String collectMyStyleSamples(MessagesController mc, long dialogId) {
        try {
            ArrayList<MessageObject> list = mc.dialogMessage.get(dialogId);
            if (list == null || list.isEmpty()) return "";
            StringBuilder sb = new StringBuilder();
            int count = 0;
            for (int i = 0; i < list.size() && count < 6; i++) {
                MessageObject m = list.get(i);
                if (m == null || m.messageOwner == null || !(m.isOut() || m.messageOwner.out)) {
                    continue;
                }
                String txt = m.messageOwner.message;
                if (TextUtils.isEmpty(txt) || txt.trim().length() < 2) continue;
                sb.append("- ").append(trim(txt, 90)).append('\n');
                count++;
            }
            return sb.toString();
        } catch (Throwable t) {
            return "";
        }
    }

    private static String buildName(TLRPC.User u) {
        String f = u.first_name != null ? u.first_name : "";
        String l = u.last_name != null ? u.last_name : "";
        String full = (f + " " + l).trim();
        return full.isEmpty() ? "Friend" : full;
    }

    private static void appendLog(String sender, String incoming, String reply) {
        SharedPreferences p = getPrefs();
        if (p == null) return;
        String stamp = new SimpleDateFormat("dd MMM, hh:mm a", Locale.US).format(new Date());
        String entry = "[" + stamp + "] " + sender + ": " + trim(incoming, 60) + "\n→ " + trim(reply, 120) + "\n\n";
        String prev = p.getString(KEY_LOG, "");
        String next = entry + prev;
        if (next.length() > 4000) {
            next = next.substring(0, 4000);
        }
        p.edit().putString(KEY_LOG, next).apply();
    }

    private static String trim(String s, int max) {
        if (s == null) return "";
        String one = s.replace('\n', ' ').trim();
        return one.length() > max ? one.substring(0, max) + "..." : one;
    }

    public static void showSettingsDialog(BaseFragment fragment, Runnable onChanged) {
        if (fragment == null) return;
        Activity activity = fragment.getParentActivity();
        if (activity == null) return;

        CharSequence[] items = {
                "💬  Open Interactive AI Command Panel (Smart Memory)",
                badge(isEnabled()) + "  Enable AI Auto-Reply (DMs Only)",
                badge(isTalkLikeMe()) + "  Talk Like Me Mode (Mirror My Tone)",
                badge(isOnlyWhenOffline()) + "  Only When Offline / App in Background",
                badge(isAddTag()) + "  Add '🤖 [Auto-Reply]' Tag",
                "✍️  Set My Instructions / Briefing (What to tell)",
                "👤  Per-Person Rules (" + getRulesCount() + " saved)",
                "🕒  Schedule: " + getScheduleLabel() + " (Tap to change)",
                "⏱  Cooldown per chat: " + getCooldownMinutes() + " min (Tap to cycle)",
                "📋  View Sent Auto-Reply Log",
                "🔑  Configure AI API Keys (Gemini / OpenAI / Meta)"
        };

        AlertDialog.Builder builder = new AlertDialog.Builder(activity);
        builder.setTitle("AI Auto-Reply · Keshav Singh");
        builder.setItems(items, (dialog, which) -> {
            switch (which) {
                case 0:
                    fragment.presentFragment(new QuizGramCommandPanelActivity());
                    return;
                case 1:
                    if (!isEnabled() && QuizGramConfig.countConfiguredAiProviders(activity) == 0) {
                        Toast.makeText(activity, "Add at least 1 AI API key first (Gemini / OpenAI / Meta).", Toast.LENGTH_LONG).show();
                        QuizGramConfig.showAiKeysDialog(fragment, null);
                        return;
                    }
                    setEnabled(!isEnabled());
                    break;
                case 2:
                    setTalkLikeMe(!isTalkLikeMe());
                    break;
                case 3:
                    setOnlyWhenOffline(!isOnlyWhenOffline());
                    break;
                case 4:
                    setAddTag(!isAddTag());
                    break;
                case 5:
                    showPersonaDialog(fragment, onChanged);
                    return;
                case 6:
                    showContactRulesDialog(fragment, onChanged);
                    return;
                case 7: {
                    int s = getStartHour();
                    if (s < 0) setSchedule(22, 7);       // Night 10 PM -> 7 AM
                    else if (s == 22) setSchedule(8, 20); // Study Day 8 AM -> 8 PM
                    else if (s == 8) setSchedule(9, 17);  // Class 9 AM -> 5 PM
                    else setSchedule(-1, -1);             // Always while ON
                    break;
                }
                case 8: {
                    int c = getCooldownMinutes();
                    setCooldownMinutes(c == 1 ? 5 : (c == 5 ? 15 : (c == 15 ? 30 : 1)));
                    break;
                }
                case 9:
                    showLogDialog(fragment);
                    return;
                case 10:
                    QuizGramConfig.showAiKeysDialog(fragment, null);
                    return;
            }
            if (onChanged != null) onChanged.run();
            showSettingsDialog(fragment, onChanged);
        });
        builder.setPositiveButton("Done", null);
        fragment.showDialog(builder.create());
    }

    private static void showPersonaDialog(BaseFragment fragment, Runnable onChanged) {
        Activity activity = fragment.getParentActivity();
        if (activity == null) return;

        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(AndroidUtilities.dp(20), AndroidUtilities.dp(10), AndroidUtilities.dp(20), AndroidUtilities.dp(6));

        TextView note = new TextView(activity);
        note.setText("Tell QuizGram what to say & how to talk while Auto-Reply is ON:");
        note.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f);
        note.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        box.addView(note, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 8));

        EditTextBoldCursor input = new EditTextBoldCursor(activity);
        input.setText(getPersona());
        input.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f);
        input.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        input.setCursorColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        input.setBackgroundDrawable(Theme.createEditTextDrawable(activity, false));
        box.addView(input, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        AlertDialog.Builder builder = new AlertDialog.Builder(activity);
        builder.setTitle("Global Auto-Reply Instructions");
        builder.setView(box);
        builder.setPositiveButton("Save", (d, w) -> {
            setPersona(input.getText().toString());
            Toast.makeText(activity, "Instructions saved!", Toast.LENGTH_SHORT).show();
            if (onChanged != null) onChanged.run();
        });
        builder.setNeutralButton("Reset", (d, w) -> {
            setPersona("");
            Toast.makeText(activity, "Reset to default.", Toast.LENGTH_SHORT).show();
            if (onChanged != null) onChanged.run();
        });
        builder.setNegativeButton("Cancel", null);
        fragment.showDialog(builder.create());
    }

    private static void showContactRulesDialog(BaseFragment fragment, Runnable onChanged) {
        Activity activity = fragment.getParentActivity();
        if (activity == null) return;
        SharedPreferences p = getPrefs();
        if (p == null) return;

        final StringBuilder listText = new StringBuilder();
        int count = 0;
        try {
            JSONArray arr = new JSONArray(p.getString(KEY_RULES_JSON, "[]"));
            count = arr.length();
            for (int i = 0; i < count; i++) {
                JSONObject o = arr.getJSONObject(i);
                listText.append("• ").append(o.optString("who", "")).append(": ")
                        .append(o.optString("rule", "")).append("\n\n");
            }
        } catch (Throwable ignored) {
        }

        ScrollView scroll = new ScrollView(activity);
        TextView tv = new TextView(activity);
        int pad = AndroidUtilities.dp(20);
        tv.setPadding(pad, pad / 2, pad, pad / 2);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f);
        tv.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        tv.setText(count == 0
                ? "No per-person rules yet.\nTap '+ Add Rule' to tell AI how to talk to a specific person (e.g. Mom, Rahul, @username)."
                : listText.toString());
        scroll.addView(tv);

        AlertDialog.Builder builder = new AlertDialog.Builder(activity);
        builder.setTitle("Per-Person Rules (" + count + ")");
        builder.setView(scroll);
        builder.setPositiveButton("+ Add Rule", (d, w) -> showAddRuleDialog(fragment, onChanged));
        if (count > 0) {
            builder.setNeutralButton("Clear All", (d, w) -> {
                p.edit().putString(KEY_RULES_JSON, "[]").apply();
                Toast.makeText(activity, "All contact rules cleared.", Toast.LENGTH_SHORT).show();
                if (onChanged != null) onChanged.run();
            });
        }
        builder.setNegativeButton("Close", null);
        fragment.showDialog(builder.create());
    }

    private static void showAddRuleDialog(BaseFragment fragment, Runnable onChanged) {
        Activity activity = fragment.getParentActivity();
        if (activity == null) return;
        SharedPreferences p = getPrefs();
        if (p == null) return;

        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(AndroidUtilities.dp(20), AndroidUtilities.dp(10), AndroidUtilities.dp(20), AndroidUtilities.dp(6));

        TextView l1 = new TextView(activity);
        l1.setText("Person's name or @username:");
        l1.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f);
        l1.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        box.addView(l1);

        EditTextBoldCursor whoInput = new EditTextBoldCursor(activity);
        whoInput.setHint("e.g. Rahul or @rahul123");
        whoInput.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f);
        whoInput.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        whoInput.setHintTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteHintText));
        whoInput.setSingleLine(true);
        whoInput.setBackgroundDrawable(Theme.createEditTextDrawable(activity, false));
        box.addView(whoInput, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 40, 0, 2, 0, 10));

        TextView l2 = new TextView(activity);
        l2.setText("How should AI talk to them?");
        l2.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f);
        l2.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        box.addView(l2);

        EditTextBoldCursor ruleInput = new EditTextBoldCursor(activity);
        ruleInput.setHint("e.g. Talk casually in Hinglish, say I'll call after 8 PM");
        ruleInput.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f);
        ruleInput.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        ruleInput.setHintTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteHintText));
        ruleInput.setBackgroundDrawable(Theme.createEditTextDrawable(activity, false));
        box.addView(ruleInput, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 4));

        AlertDialog.Builder builder = new AlertDialog.Builder(activity);
        builder.setTitle("Add Person Rule");
        builder.setView(box);
        builder.setPositiveButton("Save Rule", (d, w) -> {
            String who = whoInput.getText().toString().trim();
            String rule = ruleInput.getText().toString().trim();
            if (who.isEmpty() || rule.isEmpty()) {
                Toast.makeText(activity, "Enter both name and instruction.", Toast.LENGTH_SHORT).show();
                return;
            }
            try {
                JSONArray arr = new JSONArray(p.getString(KEY_RULES_JSON, "[]"));
                JSONObject o = new JSONObject();
                o.put("who", who);
                o.put("rule", rule);
                arr.put(o);
                p.edit().putString(KEY_RULES_JSON, arr.toString()).apply();
                Toast.makeText(activity, "Rule added for " + who + "!", Toast.LENGTH_SHORT).show();
                if (onChanged != null) onChanged.run();
            } catch (Throwable ignored) {
            }
        });
        builder.setNegativeButton("Cancel", null);
        fragment.showDialog(builder.create());
    }

    private static void showLogDialog(BaseFragment fragment) {
        Activity activity = fragment.getParentActivity();
        if (activity == null) return;
        SharedPreferences p = getPrefs();
        String log = p != null ? p.getString(KEY_LOG, "") : "";

        ScrollView scroll = new ScrollView(activity);
        TextView tv = new TextView(activity);
        int pad = AndroidUtilities.dp(20);
        tv.setPadding(pad, pad / 2, pad, pad / 2);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f);
        tv.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        tv.setTextIsSelectable(true);
        tv.setText(TextUtils.isEmpty(log) ? "No auto-replies sent yet." : log);
        scroll.addView(tv);

        AlertDialog.Builder builder = new AlertDialog.Builder(activity);
        builder.setTitle("Auto-Reply Log");
        builder.setView(scroll);
        if (!TextUtils.isEmpty(log)) {
            builder.setNeutralButton("Clear Log", (d, w) -> {
                if (p != null) p.edit().remove(KEY_LOG).apply();
                Toast.makeText(activity, "Log cleared.", Toast.LENGTH_SHORT).show();
            });
        }
        builder.setPositiveButton("Close", null);
        fragment.showDialog(builder.create());
    }

    private static String badge(boolean on) {
        return on ? "[ON ]" : "[OFF]";
    }
}
