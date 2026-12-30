package tw.nekomimi.nekogram.quizgram;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarMenu;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Interactive, memory-backed AI Command Panel created for Keshav Singh.
 * Understands natural Hindi, Hinglish, and English commands + emotional tone,
 * executes Auto-Reply / Ghost Mode / Rules / Schedule changes immediately,
 * and remembers context across restarts.
 */
public class QuizGramCommandPanelActivity extends BaseFragment {

    private static final int MENU_SETTINGS = 1;
    private static final int MENU_CLEAR_MEMORY = 2;

    private static final String CMD_SYSTEM_PROMPT =
            "You are Keshav Singh's smart, empathetic, personal AI controller inside QuizGram. "
            + "You understand Hindi, Hinglish, and English — including Keshav's emotions, mood, and intentions. "
            + "Respond ONLY with a valid raw JSON object (no markdown fences, no extra text outside JSON) using this schema:\n"
            + "{\n"
            + "  \"reply\": \"Warm, concise, natural reply to Keshav in his language confirming what you understood & did\",\n"
            + "  \"actions\": {\n"
            + "    \"enabled\": true/false (omit if unchanged),\n"
            + "    \"talkLikeMe\": true/false (omit if unchanged),\n"
            + "    \"onlyWhenOffline\": true/false (omit if unchanged),\n"
            + "    \"addTag\": true/false (omit if unchanged),\n"
            + "    \"ghostMode\": true/false (omit if unchanged),\n"
            + "    \"persona\": \"updated global instructions for auto-reply\" (omit if unchanged),\n"
            + "    \"mood\": \"short tone/emotion like warm, funny, calm, strict, caring\" (omit if unchanged),\n"
            + "    \"scheduleStart\": 0..23 or -1 (omit if unchanged),\n"
            + "    \"scheduleEnd\": 0..23 or -1 (omit if unchanged),\n"
            + "    \"cooldownMin\": 1..60 (omit if unchanged),\n"
            + "    \"addRule\": {\"who\": \"name or @username\", \"rule\": \"how to talk to them\"} (omit if none),\n"
            + "    \"clearRules\": true (omit unless asked to clear all rules)\n"
            + "  }\n"
            + "}\n"
            + "If Keshav is just chatting or asking status, omit actions you don't need and answer warmly using the current state and memory.";

    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "QuizGram-CmdPanel");
        t.setDaemon(true);
        return t;
    });

    private TextView liveStatusView;
    private ScrollView scrollView;
    private LinearLayout chatContainer;
    private EditText inputField;
    private boolean isDestroyed = false;

    @Override
    public View createView(Context context) {
        isDestroyed = false;

        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle("AI Command Panel");
        actionBar.setSubtitle("Smart Memory · By Keshav Singh");
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                } else if (id == MENU_SETTINGS) {
                    QuizGramAutoReply.showSettingsDialog(QuizGramCommandPanelActivity.this, () -> refreshStatusBar());
                } else if (id == MENU_CLEAR_MEMORY) {
                    QuizGramAutoReply.clearCommandMemory();
                    chatContainer.removeAllViews();
                    addBotBubble(context, "Memory saaf kar di hai bhai! Ab batao kya karna hai?");
                    refreshStatusBar();
                }
            }
        });

        ActionBarMenu menu = actionBar.createMenu();
        menu.addItem(MENU_SETTINGS, R.drawable.msg_settings).setContentDescription("Classic Settings");
        menu.addItem(MENU_CLEAR_MEMORY, R.drawable.msg_delete).setContentDescription("Clear Memory");

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));
        fragmentView = root;

        // Live state bar
        liveStatusView = new TextView(context);
        liveStatusView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f);
        liveStatusView.setTypeface(AndroidUtilities.bold());
        liveStatusView.setGravity(Gravity.CENTER);
        liveStatusView.setPadding(AndroidUtilities.dp(12), AndroidUtilities.dp(8), AndroidUtilities.dp(12), AndroidUtilities.dp(8));
        liveStatusView.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
        refreshStatusBar();
        root.addView(liveStatusView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        // Quick 1-tap command chips
        HorizontalScrollView chipScroll = new HorizontalScrollView(context);
        chipScroll.setHorizontalScrollBarEnabled(false);
        chipScroll.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
        LinearLayout chipRow = new LinearLayout(context);
        chipRow.setOrientation(LinearLayout.HORIZONTAL);
        chipRow.setPadding(AndroidUtilities.dp(10), AndroidUtilities.dp(2), AndroidUtilities.dp(10), AndroidUtilities.dp(8));

        String[][] quickCmds = {
                {"Auto-Reply ON", "auto reply on"},
                {"Auto-Reply OFF", "auto reply off"},
                {"Talk Like Me", "meri tarah baat karna on karo"},
                {"Ghost ON", "ghost on"},
                {"Ghost OFF", "ghost off"},
                {"Memory", "memory"},
                {"Status", "status"}
        };
        for (int i = 0; i < quickCmds.length; i++) {
            final String cmd = quickCmds[i][1];
            TextView chip = new TextView(context);
            chip.setText(quickCmds[i][0]);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11.5f);
            chip.setTypeface(AndroidUtilities.bold());
            chip.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4));
            chip.setPadding(AndroidUtilities.dp(10), AndroidUtilities.dp(5), AndroidUtilities.dp(10), AndroidUtilities.dp(5));
            chip.setBackground(makeBg(Theme.getColor(Theme.key_windowBackgroundGray), 14, Theme.getColor(Theme.key_divider)));
            chip.setOnClickListener(v -> handleCommand(context, cmd));
            chipRow.addView(chip, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, i == 0 ? 0 : 6, 0, 0, 0));
        }
        chipScroll.addView(chipRow);
        root.addView(chipScroll, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        View div = new View(context);
        div.setBackgroundColor(Theme.getColor(Theme.key_divider));
        root.addView(div, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 1));

        // Conversation area with persistent memory
        scrollView = new ScrollView(context);
        scrollView.setFillViewport(true);
        chatContainer = new LinearLayout(context);
        chatContainer.setOrientation(LinearLayout.VERTICAL);
        chatContainer.setPadding(AndroidUtilities.dp(12), AndroidUtilities.dp(12), AndroidUtilities.dp(12), AndroidUtilities.dp(12));
        scrollView.addView(chatContainer, new ScrollView.LayoutParams(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        root.addView(scrollView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 0, 1f));

        loadMemoryIntoUi(context);

        View bottomDiv = new View(context);
        bottomDiv.setBackgroundColor(Theme.getColor(Theme.key_divider));
        root.addView(bottomDiv, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 1));

        // Composer
        LinearLayout composer = new LinearLayout(context);
        composer.setOrientation(LinearLayout.HORIZONTAL);
        composer.setGravity(Gravity.BOTTOM);
        composer.setBackgroundColor(Theme.getColor(Theme.key_chat_messagePanelBackground));
        composer.setPadding(AndroidUtilities.dp(10), AndroidUtilities.dp(8), AndroidUtilities.dp(10), AndroidUtilities.dp(8));

        inputField = new EditText(context);
        inputField.setHint("Batao kya karna hai (Hindi / Hinglish / English)...");
        inputField.setHintTextColor(Theme.getColor(Theme.key_chat_messagePanelHint));
        inputField.setTextColor(Theme.getColor(Theme.key_chat_messagePanelText));
        inputField.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14.5f);
        inputField.setBackground(null);
        inputField.setMaxLines(4);
        inputField.setPadding(AndroidUtilities.dp(6), AndroidUtilities.dp(8), AndroidUtilities.dp(6), AndroidUtilities.dp(8));
        composer.addView(inputField, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, Gravity.CENTER_VERTICAL));

        FrameLayout sendBtn = new FrameLayout(context);
        GradientDrawable sendBg = new GradientDrawable();
        sendBg.setShape(GradientDrawable.OVAL);
        sendBg.setColor(Theme.getColor(Theme.key_featuredStickers_addButton));
        sendBtn.setBackground(sendBg);
        ImageView sendIcon = new ImageView(context);
        sendIcon.setImageResource(R.drawable.send_plane_24);
        sendIcon.setColorFilter(new PorterDuffColorFilter(Theme.getColor(Theme.key_featuredStickers_buttonText), PorterDuff.Mode.SRC_IN));
        sendBtn.addView(sendIcon, LayoutHelper.createFrame(22, 22, Gravity.CENTER));
        sendBtn.setOnClickListener(v -> {
            String text = inputField.getText().toString().trim();
            if (!text.isEmpty()) {
                inputField.setText("");
                handleCommand(context, text);
            }
        });
        composer.addView(sendBtn, LayoutHelper.createLinear(40, 40, Gravity.BOTTOM, 8, 0, 0, 0));
        root.addView(composer, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        return fragmentView;
    }

    @Override
    public void onFragmentDestroy() {
        isDestroyed = true;
        super.onFragmentDestroy();
    }

    private void loadMemoryIntoUi(Context context) {
        JSONArray mem = QuizGramAutoReply.getCommandMemory();
        if (mem.length() == 0) {
            addBotBubble(context,
                    "Namaste Keshav! Main aapka smart AI Command Panel hoon.\n"
                    + "Mujhse apni bhasha me baat karein — jaise:\n"
                    + "• \"Main 2 ghante padhne ja raha hoon, auto reply on kar do aur sabko pyar se batana\"\n"
                    + "• \"Rahul ko mazak me bolna ki raat 9 baje call karunga\"\n"
                    + "• \"Meri tarah baat karo\"\n"
                    + "• \"Ab main aa gaya, band kar do\"\n"
                    + "• \"Ghost mode on\"");
            return;
        }
        for (int i = 0; i < mem.length(); i++) {
            try {
                JSONObject o = mem.getJSONObject(i);
                String r = o.optString("r", "assistant");
                String t = o.optString("t", "");
                if ("user".equals(r)) {
                    addUserBubble(context, t);
                } else {
                    addBotBubble(context, t);
                }
            } catch (Throwable ignored) {
            }
        }
        scrollToBottom();
    }

    private void refreshStatusBar() {
        if (liveStatusView == null) return;
        String ar = QuizGramAutoReply.isEnabled() ? "● AUTO-REPLY ON" : "○ Auto-Reply OFF";
        String tone = QuizGramAutoReply.isTalkLikeMe() ? "Talk Like Me" : "Assistant";
        String ghost = QuizGramPrivacy.isGhostMode() ? " · GHOST ON" : "";
        int rules = QuizGramAutoReply.getRulesCount();
        liveStatusView.setText(ar + " · " + tone + ghost + " · Rules: " + rules);
        liveStatusView.setTextColor(QuizGramAutoReply.isEnabled() ? 0xFF0F766E : Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
    }

    private void handleCommand(Context context, String rawText) {
        addUserBubble(context, rawText);
        QuizGramAutoReply.appendCommandMemory("user", rawText);

        // Instant <10ms local fast-path for simple commands
        String lower = rawText.trim().toLowerCase(Locale.US);
        String fastReply = tryLocalFastPath(context, lower);
        if (fastReply != null) {
            addBotBubble(context, fastReply);
            QuizGramAutoReply.appendCommandMemory("assistant", fastReply);
            refreshStatusBar();
            scrollToBottom();
            return;
        }

        final TextView thinking = addBotBubble(context, "Samajh raha hoon...");
        scrollToBottom();

        final Context appCtx = context.getApplicationContext();
        final String stateSummary = QuizGramAutoReply.getLiveStateSummaryForAi();
        final JSONArray mem = QuizGramAutoReply.getCommandMemory();

        executor.execute(() -> {
            try {
                StringBuilder prompt = new StringBuilder();
                prompt.append("CURRENT LIVE STATE:\n").append(stateSummary).append("\n\n");
                if (mem.length() > 0) {
                    prompt.append("RECENT MEMORY:\n");
                    int start = Math.max(0, mem.length() - 10);
                    for (int i = start; i < mem.length(); i++) {
                        JSONObject o = mem.optJSONObject(i);
                        if (o != null) {
                            prompt.append(o.optString("r")).append(": ").append(o.optString("t")).append('\n');
                        }
                    }
                    prompt.append('\n');
                }
                prompt.append("NEW MESSAGE FROM KESHAV:\n\"").append(rawText).append("\"\n");

                String raw = QuizGramAiClient.askBestAvailableSync(appCtx, CMD_SYSTEM_PROMPT, prompt.toString());
                String jsonStr = extractJsonObject(raw);
                JSONObject obj = new JSONObject(jsonStr);
                String replyText = obj.optString("reply", "Ho gaya bhai!");
                JSONObject actions = obj.optJSONObject("actions");

                AndroidUtilities.runOnUIThread(() -> {
                    if (isDestroyed) return;
                    String actionBadge = applyActions(actions);
                    String finalMsg = TextUtils.isEmpty(actionBadge) ? replyText : (replyText + "\n\n" + actionBadge);
                    thinking.setText(finalMsg);
                    QuizGramAutoReply.appendCommandMemory("assistant", finalMsg);
                    refreshStatusBar();
                    scrollToBottom();
                });
            } catch (Throwable t) {
                String err = t.getMessage() != null ? t.getMessage() : "API error";
                AndroidUtilities.runOnUIThread(() -> {
                    if (isDestroyed) return;
                    thinking.setText("Error: " + err + "\n(Tip: Check AI API key via gear icon above, or use quick chips like 'auto reply on' / 'ghost on'.)");
                    thinking.setTextColor(0xFFD32F2F);
                    scrollToBottom();
                });
            }
        });
    }

    private String tryLocalFastPath(Context context, String lower) {
        if (lower.equals("auto reply on") || lower.equals("on") || lower.equals("start")) {
            if (QuizGramConfig.countConfiguredAiProviders(context) == 0) {
                return "Pehle upar gear icon se kam se kam 1 AI API key (Gemini / OpenAI / Meta) add kar do bhai!";
            }
            QuizGramAutoReply.setEnabled(true);
            return "Auto-Reply ON kar diya hai bhai! Ab jab aap offline honge, main aapke hisaab se jawab dunga.";
        }
        if (lower.equals("auto reply off") || lower.equals("off") || lower.equals("stop") || lower.equals("band")) {
            QuizGramAutoReply.setEnabled(false);
            return "Auto-Reply band kar diya hai bhai. Welcome back!";
        }
        if (lower.equals("ghost on")) {
            QuizGramPrivacy.setGhostMode(true);
            return "Ghost Mode ON ho gaya (read, typing, online, story view sab hidden).";
        }
        if (lower.equals("ghost off")) {
            QuizGramPrivacy.setGhostMode(false);
            return "Ghost Mode OFF kar diya hai.";
        }
        if (lower.equals("memory") || lower.equals("memory dikhao")) {
            return "Long-Term Personal Memory (Local on device):\n\n" + QuizGramAutoReply.getAllLongTermMemoryText();
        }
        if (lower.equals("status")) {
            return "Live Status:\n"
                    + "• Auto-Reply: " + (QuizGramAutoReply.isEnabled() ? "ON" : "OFF") + "\n"
                    + "• Mode: " + (QuizGramAutoReply.isTalkLikeMe() ? "Talk Like Me" : "Assistant") + "\n"
                    + "• Mood: " + QuizGramAutoReply.getMood() + "\n"
                    + "• Long-Term Profiles: " + QuizGramAutoReply.getLongTermProfilesCount()
                    + " (" + QuizGramAutoReply.getGlobalSamplesCount() + " style lines)\n"
                    + "• Schedule: " + QuizGramAutoReply.getScheduleLabel() + "\n"
                    + "• Ghost Mode: " + (QuizGramPrivacy.isGhostMode() ? "ON" : "OFF") + "\n"
                    + "• Contact Rules: " + QuizGramAutoReply.getRulesSummary();
        }
        return null;
    }

    private String applyActions(JSONObject actions) {
        if (actions == null) return "";
        StringBuilder done = new StringBuilder();
        try {
            if (actions.has("enabled")) {
                boolean en = actions.getBoolean("enabled");
                QuizGramAutoReply.setEnabled(en);
                done.append("✓ Auto-Reply: ").append(en ? "ON" : "OFF").append('\n');
            }
            if (actions.has("talkLikeMe")) {
                boolean tlm = actions.getBoolean("talkLikeMe");
                QuizGramAutoReply.setTalkLikeMe(tlm);
                done.append("✓ Talk Like Me: ").append(tlm ? "ON" : "OFF").append('\n');
            }
            if (actions.has("onlyWhenOffline")) {
                boolean off = actions.getBoolean("onlyWhenOffline");
                QuizGramAutoReply.setOnlyWhenOffline(off);
                done.append("✓ Only When Offline: ").append(off ? "ON" : "OFF").append('\n');
            }
            if (actions.has("addTag")) {
                boolean tag = actions.getBoolean("addTag");
                QuizGramAutoReply.setAddTag(tag);
                done.append("✓ AI Tag: ").append(tag ? "ON" : "OFF").append('\n');
            }
            if (actions.has("ghostMode")) {
                boolean gm = actions.getBoolean("ghostMode");
                QuizGramPrivacy.setGhostMode(gm);
                done.append("✓ Ghost Mode: ").append(gm ? "ON" : "OFF").append('\n');
            }
            if (actions.has("persona")) {
                String p = actions.optString("persona", "").trim();
                if (!p.isEmpty()) {
                    QuizGramAutoReply.setPersona(p);
                    done.append("✓ Instructions updated\n");
                }
            }
            if (actions.has("mood")) {
                String m = actions.optString("mood", "").trim();
                if (!m.isEmpty()) {
                    QuizGramAutoReply.setMood(m);
                    done.append("✓ Mood set: ").append(m).append('\n');
                }
            }
            if (actions.has("scheduleStart") && actions.has("scheduleEnd")) {
                int s = actions.optInt("scheduleStart", -1);
                int e = actions.optInt("scheduleEnd", -1);
                QuizGramAutoReply.setSchedule(s, e);
                done.append("✓ Schedule: ").append(QuizGramAutoReply.getScheduleLabel()).append('\n');
            }
            if (actions.has("cooldownMin")) {
                int cm = actions.optInt("cooldownMin", 5);
                QuizGramAutoReply.setCooldownMinutes(cm);
                done.append("✓ Cooldown: ").append(cm).append(" min\n");
            }
            if (actions.optBoolean("clearRules", false)) {
                QuizGramAutoReply.clearAllRules();
                done.append("✓ Cleared all contact rules\n");
            }
            JSONObject rule = actions.optJSONObject("addRule");
            if (rule != null) {
                String who = rule.optString("who", "").trim();
                String text = rule.optString("rule", "").trim();
                if (!who.isEmpty() && !text.isEmpty()) {
                    QuizGramAutoReply.addOrUpdateRule(who, text);
                    done.append("✓ Rule saved for ").append(who).append('\n');
                }
            }
        } catch (Throwable ignored) {
        }
        return done.toString().trim();
    }

    private static String extractJsonObject(String raw) {
        if (raw == null) return "{}";
        String trimmed = raw.trim();
        int start = trimmed.indexOf('{');
        int end = trimmed.lastIndexOf('}');
        if (start >= 0 && end > start) {
            return trimmed.substring(start, end + 1);
        }
        return trimmed;
    }

    private void addUserBubble(Context context, String text) {
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.RIGHT);
        row.setPadding(AndroidUtilities.dp(42), AndroidUtilities.dp(4), 0, AndroidUtilities.dp(6));

        TextView tv = new TextView(context);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f);
        tv.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        tv.setPadding(AndroidUtilities.dp(14), AndroidUtilities.dp(9), AndroidUtilities.dp(14), AndroidUtilities.dp(9));
        tv.setBackground(makeBg(Theme.getColor(Theme.key_chat_outBubble), 14, 0));

        row.addView(tv, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
        chatContainer.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
    }

    private TextView addBotBubble(Context context, String text) {
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.LEFT);
        row.setPadding(0, AndroidUtilities.dp(4), AndroidUtilities.dp(34), AndroidUtilities.dp(6));

        TextView tv = new TextView(context);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f);
        tv.setTextIsSelectable(true);
        tv.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        tv.setPadding(AndroidUtilities.dp(14), AndroidUtilities.dp(10), AndroidUtilities.dp(14), AndroidUtilities.dp(10));
        tv.setBackground(makeBg(Theme.getColor(Theme.key_chat_inBubble), 14, Theme.getColor(Theme.key_divider)));

        row.addView(tv, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
        chatContainer.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        return tv;
    }

    private void scrollToBottom() {
        if (scrollView == null) return;
        scrollView.post(() -> {
            if (scrollView != null && !isDestroyed) {
                scrollView.fullScroll(View.FOCUS_DOWN);
            }
        });
    }

    private static GradientDrawable makeBg(int fill, int radiusDp, int stroke) {
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.RECTANGLE);
        gd.setCornerRadius(AndroidUtilities.dp(radiusDp));
        gd.setColor(fill);
        if (stroke != 0) {
            gd.setStroke(AndroidUtilities.dp(0.75f), stroke);
        }
        return gd;
    }
}
