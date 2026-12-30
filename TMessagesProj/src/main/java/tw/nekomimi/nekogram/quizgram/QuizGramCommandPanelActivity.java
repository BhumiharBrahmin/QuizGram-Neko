package tw.nekomimi.nekogram.quizgram;

import android.content.Context;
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
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Interactive, memory-backed AI Command Panel created for Keshav Singh.
 * Works BOTH offline (instant local Hindi/Hinglish/English brain — never stuck!)
 * AND online via Gemini (Primary) + any enabled Custom AI Engine.
 */
public class QuizGramCommandPanelActivity extends BaseFragment {

    private static final int MENU_ENGINES = 3;
    private static final int MENU_SETTINGS = 1;
    private static final int MENU_CLEAR_MEMORY = 2;

    private static final String CMD_SYSTEM_PROMPT =
            "You are Keshav Singh's smart, empathetic personal AI assistant inside QuizGram. "
            + "You HAVE DIRECT LOCAL ACCESS to Keshav's own cached personal chats provided below under 'CHAT CONTEXT' (on Keshav's own device, via Keshav's own API key). "
            + "NEVER say 'privacy/security ki wajah se nahi padh sakta' or refuse to read the provided CHAT CONTEXT — directly read, analyze, and answer warmly and accurately in Hindi/Hinglish/English! "
            + "IMPORTANT: Do NOT emit 'mood' or 'addRule' unless Keshav EXPLICITLY asks to change mood or add a new rule.\n"
            + "Respond ONLY with a valid raw JSON object (no markdown fences) using this schema:\n"
            + "{\n"
            + "  \"reply\": \"Warm, direct, insightful reply to Keshav in his language\",\n"
            + "  \"actions\": {\n"
            + "    \"enabled\": true/false (omit if unchanged),\n"
            + "    \"talkLikeMe\": true/false (omit if unchanged),\n"
            + "    \"onlyWhenOffline\": true/false (omit if unchanged),\n"
            + "    \"addTag\": true/false (omit if unchanged),\n"
            + "    \"ghostMode\": true/false (omit if unchanged),\n"
            + "    \"persona\": \"updated global instructions for auto-reply\" (omit if unchanged),\n"
            + "    \"mood\": \"ONLY if Keshav asks to change mood\" (omit otherwise),\n"
            + "    \"scheduleStart\": 0..23 or -1 (omit if unchanged),\n"
            + "    \"scheduleEnd\": 0..23 or -1 (omit if unchanged),\n"
            + "    \"cooldownMin\": 1..60 (omit if unchanged),\n"
            + "    \"addRule\": {\"who\": \"name\", \"rule\": \"instruction\"} (ONLY if explicitly asked),\n"
            + "    \"clearRules\": true (omit unless asked to clear all rules)\n"
            + "  }\n"
            + "}";

    private static final Pattern RULE_KO_BOL = Pattern.compile("(?i)^([a-z0-9_@]+)\\s+ko\\s+(?:bol(?:\\s+dena)?|bata(?:\\s+dena)?|keh(?:\\s+dena)?|reply\\s+kar(?:\\s+dena)?)\\s+(.+)$");
    private static final Pattern RULE_SE_BAAT = Pattern.compile("(?i)^([a-z0-9_@]+)\\s+se\\s+(.+?)\\s+(?:baat|talk).*$");
    private static final Pattern RULE_TELL = Pattern.compile("(?i)^tell\\s+([a-z0-9_@]+)\\s+(.+)$");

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
        actionBar.setSubtitle("Offline Brain + Gemini · Keshav Singh");
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                } else if (id == MENU_ENGINES) {
                    QuizGramAiEngines.showEnginesManagerDialog(QuizGramCommandPanelActivity.this, () -> refreshStatusBar(context));
                } else if (id == MENU_SETTINGS) {
                    QuizGramAutoReply.showSettingsDialog(QuizGramCommandPanelActivity.this, () -> refreshStatusBar(context));
                } else if (id == MENU_CLEAR_MEMORY) {
                    QuizGramAutoReply.clearCommandMemory();
                    chatContainer.removeAllViews();
                    addBotBubble(context, "Memory saaf kar di hai bhai! Ab batao kya karna hai?");
                    refreshStatusBar(context);
                }
            }
        });

        ActionBarMenu menu = actionBar.createMenu();
        menu.addItem(MENU_ENGINES, R.drawable.input_ai).setContentDescription("AI Engines");
        menu.addItem(MENU_SETTINGS, R.drawable.msg_settings).setContentDescription("Auto-Reply Settings");
        menu.addItem(MENU_CLEAR_MEMORY, R.drawable.msg_delete).setContentDescription("Clear Memory");

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));
        fragmentView = root;

        liveStatusView = new TextView(context);
        liveStatusView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f);
        liveStatusView.setTypeface(AndroidUtilities.bold());
        liveStatusView.setGravity(Gravity.CENTER);
        liveStatusView.setPadding(AndroidUtilities.dp(12), AndroidUtilities.dp(8), AndroidUtilities.dp(12), AndroidUtilities.dp(8));
        liveStatusView.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
        refreshStatusBar(context);
        root.addView(liveStatusView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        HorizontalScrollView chipScroll = new HorizontalScrollView(context);
        chipScroll.setHorizontalScrollBarEnabled(false);
        chipScroll.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
        LinearLayout chipRow = new LinearLayout(context);
        chipRow.setOrientation(LinearLayout.HORIZONTAL);
        chipRow.setPadding(AndroidUtilities.dp(10), AndroidUtilities.dp(2), AndroidUtilities.dp(10), AndroidUtilities.dp(8));

        String[][] quickCmds = {
                {"Learn Chats", "learn chats"},
                {"Auto ON", "auto reply on"},
                {"Auto OFF", "auto reply off"},
                {"Talk Like Me", "meri tarah baat karo"},
                {"Engines", "engines"},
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

        LinearLayout composer = new LinearLayout(context);
        composer.setOrientation(LinearLayout.HORIZONTAL);
        composer.setGravity(Gravity.BOTTOM);
        composer.setBackgroundColor(Theme.getColor(Theme.key_chat_messagePanelBackground));
        composer.setPadding(AndroidUtilities.dp(10), AndroidUtilities.dp(8), AndroidUtilities.dp(10), AndroidUtilities.dp(8));

        inputField = new EditText(context);
        inputField.setHint("Batao kya karna hai (offline bhi kaam karega)...");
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
                    "Namaste Keshav! Main bina API ke bhi offline smart commands samajh leta hoon (aur Gemini/custom engine hone par aur smart ho jata hoon).\n\n"
                    + "Try karein:\n"
                    + "• \"Main padhne ja raha hoon, auto reply on kar do\"\n"
                    + "• \"Rahul ko bol dena raat 9 baje call karunga\"\n"
                    + "• \"Meri tarah baat karo\"\n"
                    + "• \"Ghost on\" / \"Ghost off\"\n"
                    + "• \"Engines\" (Gemini primary + custom AI add karein)");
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

    private void refreshStatusBar(Context ctx) {
        if (liveStatusView == null) return;
        String ar = QuizGramAutoReply.isEnabled() ? "● AUTO ON" : "○ Auto OFF";
        String tone = QuizGramAutoReply.isTalkLikeMe() ? "Talk Like Me" : "Assistant";
        String ghost = QuizGramPrivacy.isGhostMode() ? " · GHOST" : "";
        int eng = QuizGramAiEngines.countEnabledWithKeys(ctx);
        liveStatusView.setText(ar + " · " + tone + ghost + " · AI: " + eng + " · Rules: " + QuizGramAutoReply.getRulesCount());
        liveStatusView.setTextColor(QuizGramAutoReply.isEnabled() ? 0xFF0F766E : Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
    }

    private void handleCommand(Context context, String rawText) {
        addUserBubble(context, rawText);
        QuizGramAutoReply.appendCommandMemory("user", rawText);

        // 1. Instant <10ms offline smart engine (works even with ZERO API keys or bad internet!)
        String localReply = tryLocalSmartEngine(context, rawText);
        if (localReply != null) {
            addBotBubble(context, localReply);
            QuizGramAutoReply.appendCommandMemory("assistant", localReply);
            refreshStatusBar(context);
            scrollToBottom();
            return;
        }

        // 2. If NO enabled AI engine has a key, respond immediately offline (never hang!)
        if (QuizGramAiEngines.countEnabledWithKeys(context) == 0) {
            String offlineMsg = "Abhi koi AI engine key active nahi hai, isliye main offline mode me hoon.\n"
                    + "Phir bhi aap ye commands turant bol sakte ho:\n"
                    + "• \"auto reply on\" / \"band kar do\"\n"
                    + "• \"rahul ko bol dena 9 baje milenge\"\n"
                    + "• \"meri tarah baat karo\" / \"pyar se\" / \"mazak me\"\n"
                    + "• \"ghost on\" / \"raat 10 se 7\" / \"memory\" / \"status\"\n"
                    + "Ya upar AI icon दबाकर Gemini / Groq / DeepSeek add karein!";
            addBotBubble(context, offlineMsg);
            QuizGramAutoReply.appendCommandMemory("assistant", offlineMsg);
            refreshStatusBar(context);
            scrollToBottom();
            return;
        }

        // 3. Online AI call with strict 10-second timeout fallback (NEVER stuck on "Samajh raha hoon...")
        final TextView thinking = addBotBubble(context, "Thinking...");
        final AtomicBoolean resolved = new AtomicBoolean(false);
        scrollToBottom();

        AndroidUtilities.runOnUIThread(() -> {
            if (!isDestroyed && resolved.compareAndSet(false, true)) {
                String timeoutMsg = "AI API se time par jawab nahi aaya (shayad key ya model me dikkat hai).\n"
                        + "Aap 'Engines' chip dabakar Gemini model (`gemini-2.5-flash`) ya custom AI (Groq/OpenRouter/DeepSeek) check kar sakte hain — aur offline commands turant chalte hain!";
                thinking.setText(timeoutMsg);
                QuizGramAutoReply.appendCommandMemory("assistant", timeoutMsg);
                scrollToBottom();
            }
        }, 10500L);

        final Context appCtx = context.getApplicationContext();
        final String stateSummary = QuizGramAutoReply.getLiveStateSummaryForAi();
        final JSONArray mem = QuizGramAutoReply.getCommandMemory();
        // Refresh local cache snapshot & match any person mentioned in query OR recent memory
        QuizGramAutoReply.scanAllPersonalChats(currentAccount);
        StringBuilder searchBasis = new StringBuilder(rawText);
        int memStart = Math.max(0, mem.length() - 4);
        for (int i = memStart; i < mem.length(); i++) {
            JSONObject o = mem.optJSONObject(i);
            if (o != null && "user".equals(o.optString("r"))) {
                searchBasis.append(' ').append(o.optString("t"));
            }
        }
        final String chatContext = QuizGramAutoReply.getChatContextMatchingQuery(currentAccount, searchBasis.toString());

        executor.execute(() -> {
            try {
                StringBuilder prompt = new StringBuilder();
                prompt.append("CURRENT LIVE STATE:\n").append(stateSummary).append("\n\n");
                if (!TextUtils.isEmpty(chatContext)) {
                    prompt.append("CHAT CONTEXT (Keshav's actual cached personal messages from his own phone):\n")
                            .append(chatContext).append("\n\n");
                }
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
                String replyText = obj.optString("reply", raw.trim());
                JSONObject actions = obj.optJSONObject("actions");

                AndroidUtilities.runOnUIThread(() -> {
                    if (isDestroyed || !resolved.compareAndSet(false, true)) return;
                    String actionBadge = applyActions(actions);
                    String finalMsg = TextUtils.isEmpty(actionBadge) ? replyText : (replyText + "\n\n" + actionBadge);
                    thinking.setText(finalMsg);
                    QuizGramAutoReply.appendCommandMemory("assistant", finalMsg);
                    refreshStatusBar(context);
                    scrollToBottom();
                });
            } catch (Throwable t) {
                final String err = t.getMessage() != null ? t.getMessage() : "API error";
                AndroidUtilities.runOnUIThread(() -> {
                    if (isDestroyed || !resolved.compareAndSet(false, true)) return;
                    String fallback = "API error (" + err + ").\n"
                            + "Chinta mat karo, offline commands bina API ke bhi chalte hain! Upar 'Engines' se Gemini/custom API check ya toggle kar lo.";
                    thinking.setText(fallback);
                    QuizGramAutoReply.appendCommandMemory("assistant", fallback);
                    scrollToBottom();
                });
            }
        });
    }

    private String tryLocalSmartEngine(Context context, String raw) {
        String text = raw.trim();
        String lower = text.toLowerCase(Locale.US);

        // 1. Direct menu actions
        if (lower.equals("learn chats") || lower.equals("scan chats") || lower.contains("saare chat padh") || lower.contains("सारे चैट पढ़")) {
            int learned = QuizGramAutoReply.scanAllPersonalChats(currentAccount);
            return "Maine aapke " + learned + " personal chats scan karke local Long-Term Memory me save kar liye hain!\n\n"
                    + QuizGramAutoReply.getAllLongTermMemoryText()
                    + "\nAb kisi ka bhi naam lekar poochho — main seedha uska chat padh kar bata dunga!";
        }
        if (lower.equals("engines") || lower.equals("api") || lower.equals("chatbot")) {
            QuizGramAiEngines.showEnginesManagerDialog(QuizGramCommandPanelActivity.this, () -> refreshStatusBar(context));
            return "AI Engines Manager khol diya hai (Gemini Primary + custom AI add/ON/OFF karein).";
        }
        if (lower.equals("memory") || lower.contains("memory dikhao") || lower.contains("kya yaad")) {
            return "Long-Term Personal Memory (Local):\n\n" + QuizGramAutoReply.getAllLongTermMemoryText();
        }
        if (lower.equals("rules") || lower.contains("rules dikhao")) {
            return "Saved Per-Person Rules:\n" + QuizGramAutoReply.getRulesSummary();
        }
        if (lower.equals("clear rules") || lower.contains("rules hata")) {
            QuizGramAutoReply.clearAllRules();
            return "Saare contact rules clear kar diye hain.";
        }
        if (lower.equals("clear memory") || lower.contains("memory saaf")) {
            QuizGramAutoReply.clearCommandMemory();
            return "Command panel memory saaf kar di hai.";
        }
        if (lower.equals("status") || lower.contains("haal")) {
            return "Live Status:\n"
                    + "• Auto-Reply: " + (QuizGramAutoReply.isEnabled() ? "ON" : "OFF") + "\n"
                    + "• Mode: " + (QuizGramAutoReply.isTalkLikeMe() ? "Talk Like Me" : "Assistant") + "\n"
                    + "• Mood: " + QuizGramAutoReply.getMood() + "\n"
                    + "• Active AI Engines: " + QuizGramAiEngines.countEnabledWithKeys(context) + "\n"
                    + "• Long-Term Profiles: " + QuizGramAutoReply.getLongTermProfilesCount() + "\n"
                    + "• Schedule: " + QuizGramAutoReply.getScheduleLabel() + "\n"
                    + "• Ghost Mode: " + (QuizGramPrivacy.isGhostMode() ? "ON" : "OFF") + "\n"
                    + "• Rules: " + QuizGramAutoReply.getRulesSummary();
        }
        if (lower.equals("help") || lower.contains("madad") || lower.contains("kya kar sakte")) {
            return "Main offline bhi ye sab kar sakta hoon:\n"
                    + "• \"auto reply on\" / \"band kar do\" / \"padhne ja raha hoon\"\n"
                    + "• \"rahul ko bol dena raat 9 baje call karunga\"\n"
                    + "• \"priya se pyar se baat karna\"\n"
                    + "• \"meri tarah baat karo\"\n"
                    + "• \"ghost on\" / \"ghost off\"\n"
                    + "• \"raat 10 se 7\" / \"subah 8 se 8\" / \"hamesha\"\n"
                    + "• \"engines\" / \"memory\" / \"rules\" / \"status\"";
        }

        // 2. Per-person rule patterns ("rahul ko bol dena ...", "priya se ... baat karna", "tell aman ...")
        Matcher m1 = RULE_KO_BOL.matcher(text);
        if (m1.matches()) {
            String who = m1.group(1);
            String rule = m1.group(2);
            QuizGramAutoReply.addOrUpdateRule(who, rule);
            return "Samajh gaya bhai! '" + who + "' ke liye rule save kar diya:\n→ " + rule;
        }
        Matcher m2 = RULE_SE_BAAT.matcher(text);
        if (m2.matches()) {
            String who = m2.group(1);
            String tone = m2.group(2);
            QuizGramAutoReply.addOrUpdateRule(who, "Talk " + tone);
            return "Done bhai! '" + who + "' se ab '" + tone + "' tone me baat hogi.";
        }
        Matcher m3 = RULE_TELL.matcher(text);
        if (m3.matches()) {
            String who = m3.group(1);
            String rule = m3.group(2);
            QuizGramAutoReply.addOrUpdateRule(who, rule);
            return "Got it! Saved rule for " + who + ":\n→ " + rule;
        }

        // 3. Compound action detection (works in natural Hindi/Hinglish!)
        StringBuilder actionsDone = new StringBuilder();
        boolean matched = false;

        if (lower.contains("ghost on") || lower.contains("chhup ja") || lower.contains("hide online")) {
            QuizGramPrivacy.setGhostMode(true);
            actionsDone.append("✓ Ghost Mode: ON\n");
            matched = true;
        } else if (lower.contains("ghost off") || lower.contains("normal mode")) {
            QuizGramPrivacy.setGhostMode(false);
            actionsDone.append("✓ Ghost Mode: OFF\n");
            matched = true;
        }

        if (lower.contains("auto reply off") || lower.equals("off") || lower.equals("stop") || lower.contains("band kar") || lower.contains("aa gaya") || lower.contains("wapas aa")) {
            QuizGramAutoReply.setEnabled(false);
            actionsDone.append("✓ Auto-Reply: OFF\n");
            matched = true;
        } else if (lower.contains("auto reply on") || lower.equals("on") || lower.equals("start") || lower.contains("chalu kar")
                || lower.contains("padhne ja") || lower.contains("sone ja") || lower.contains("bahar ja") || lower.contains("busy hoon")) {
            QuizGramAutoReply.setEnabled(true);
            if (text.length() > 16 && (lower.contains("padhne") || lower.contains("sone") || lower.contains("bahar") || lower.contains("busy"))) {
                QuizGramAutoReply.setPersona("Keshav Singh is currently away/busy (" + text + "). Reply politely & naturally in 1-2 short sentences in the sender's language.");
                actionsDone.append("✓ Instructions saved\n");
            }
            actionsDone.append("✓ Auto-Reply: ON\n");
            matched = true;
        }

        if (lower.contains("meri tarah") || lower.contains("apni tarah") || lower.contains("talk like me")) {
            QuizGramAutoReply.setTalkLikeMe(true);
            actionsDone.append("✓ Talk Like Me: ON\n");
            matched = true;
        }

        if (lower.contains("mazak") || lower.contains("masti") || lower.contains("funny")) {
            QuizGramAutoReply.setMood("funny, playful, casual");
            actionsDone.append("✓ Mood: funny & playful\n");
            matched = true;
        } else if (lower.contains("pyar se") || lower.contains("warm") || lower.contains("sweet") || lower.contains("caring")) {
            QuizGramAutoReply.setMood("warm, caring, polite");
            actionsDone.append("✓ Mood: warm & caring\n");
            matched = true;
        } else if (lower.contains("serious") || lower.contains("formal")) {
            QuizGramAutoReply.setMood("calm, respectful, concise");
            actionsDone.append("✓ Mood: serious & polite\n");
            matched = true;
        } else if (lower.contains("flirt")) {
            QuizGramAutoReply.setMood("playful, charming, respectful");
            actionsDone.append("✓ Mood: playful & charming\n");
            matched = true;
        }

        if (lower.contains("raat") || lower.contains("night")) {
            QuizGramAutoReply.setSchedule(22, 7);
            actionsDone.append("✓ Schedule: 22:00 → 07:00\n");
            matched = true;
        } else if (lower.contains("hamesha") || lower.contains("always")) {
            QuizGramAutoReply.setSchedule(-1, -1);
            actionsDone.append("✓ Schedule: Always while ON\n");
            matched = true;
        }

        if (matched) {
            return "Samajh gaya Keshav! Ye changes turant kar diye hain:\n" + actionsDone.toString().trim();
        }

        // 4. Instant warm offline greetings / emotions
        if (lower.equals("hi") || lower.equals("hello") || lower.equals("hey") || lower.equals("namaste") || lower.equals("hlo")) {
            return "Namaste Keshav! Batao aaj kya set karna hai — Auto-Reply, kisi friend ke liye rule, Ghost Mode, ya AI Engines?";
        }
        if (lower.contains("kaise ho") || lower.contains("kya haal")) {
            return "Main ekdum fit aur ready hoon bhai! Tum batao, padhai kaisi chal rahi hai?";
        }
        if (lower.contains("thanks") || lower.contains("thank you") || lower.contains("shukriya")) {
            return "Are koi baat nahi bhai! Hamesha ready hoon.";
        }
        if (lower.contains("thak gaya") || lower.contains("tired") || lower.contains("sad") || lower.contains("dukhi")) {
            return "Thoda break le lo bhai, paani piyo aur relax karo. Chaho to 'auto reply on' bol do — main DMs sambhal leta hoon!";
        }
        if (lower.equals("bye") || lower.contains("good night")) {
            return "Take care bhai! Padhai aur neend dono zaroori hain. Zaroorat ho to 'auto reply on' kar dena!";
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
