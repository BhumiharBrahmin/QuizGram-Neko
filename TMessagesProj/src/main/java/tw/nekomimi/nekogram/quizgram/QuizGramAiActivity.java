package tw.nekomimi.nekogram.quizgram;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarMenu;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

import java.util.ArrayList;
import java.util.Locale;

public class QuizGramAiActivity extends BaseFragment {

    private static final int MENU_KEYS = 1;
    private static final int MENU_CLEAR = 2;

    private ScrollView scrollView;
    private LinearLayout chatContainer;
    private LinearLayout emptyStateView;
    private TextView emptyStatusView;
    private EditText inputField;
    private final TextView[] modeChips = new TextView[4];
    private int currentMode = QuizGramConfig.MODE_ALL;
    private String lastUserPrompt = "";
    private String lastSummaryContext = "";
    private boolean isDestroyed = false;

    public QuizGramAiActivity() {
        super();
    }

    public QuizGramAiActivity(Bundle args) {
        super(args);
    }

    @Override
    public View createView(Context context) {
        isDestroyed = false;
        currentMode = QuizGramConfig.getAiMode(context);

        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle("QuizGram AI");
        actionBar.setSubtitle("Gemini · OpenAI · Meta");
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                } else if (id == MENU_KEYS) {
                    QuizGramConfig.showAiKeysDialog(QuizGramAiActivity.this, () -> refreshEmptyStatus(context));
                } else if (id == MENU_CLEAR) {
                    clearChat(context);
                }
            }
        });

        ActionBarMenu menu = actionBar.createMenu();
        menu.addItem(MENU_KEYS, R.drawable.msg_settings).setContentDescription("API Keys");
        menu.addItem(MENU_CLEAR, R.drawable.msg_delete).setContentDescription("Clear chat");

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));
        fragmentView = root;

        // Mode selector strip
        LinearLayout modeBar = new LinearLayout(context);
        modeBar.setOrientation(LinearLayout.HORIZONTAL);
        modeBar.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
        modeBar.setPadding(AndroidUtilities.dp(10), AndroidUtilities.dp(8), AndroidUtilities.dp(10), AndroidUtilities.dp(8));

        String[] labels = {"All 3", "Gemini", "OpenAI", "Meta"};
        for (int i = 0; i < 4; i++) {
            final int mode = i;
            TextView chip = new TextView(context);
            chip.setText(labels[i]);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f);
            chip.setTypeface(AndroidUtilities.bold());
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(AndroidUtilities.dp(8), AndroidUtilities.dp(7), AndroidUtilities.dp(8), AndroidUtilities.dp(7));
            chip.setOnClickListener(v -> {
                currentMode = mode;
                QuizGramConfig.setAiMode(context, mode);
                updateModeChips();
            });
            modeChips[i] = chip;
            modeBar.addView(chip, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, i == 0 ? 0 : 4, 0, i == 3 ? 0 : 4, 0));
        }
        updateModeChips();
        root.addView(modeBar, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        View divider = new View(context);
        divider.setBackgroundColor(Theme.getColor(Theme.key_divider));
        root.addView(divider, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 1));

        // Scrollable chat area
        scrollView = new ScrollView(context);
        scrollView.setFillViewport(true);
        chatContainer = new LinearLayout(context);
        chatContainer.setOrientation(LinearLayout.VERTICAL);
        chatContainer.setPadding(AndroidUtilities.dp(12), AndroidUtilities.dp(12), AndroidUtilities.dp(12), AndroidUtilities.dp(12));
        scrollView.addView(chatContainer, new ScrollView.LayoutParams(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        root.addView(scrollView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 0, 1f));

        buildEmptyState(context);
        chatContainer.addView(emptyStateView);

        // Composer bar
        View bottomDivider = new View(context);
        bottomDivider.setBackgroundColor(Theme.getColor(Theme.key_divider));
        root.addView(bottomDivider, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 1));

        LinearLayout composer = new LinearLayout(context);
        composer.setOrientation(LinearLayout.HORIZONTAL);
        composer.setGravity(Gravity.BOTTOM);
        composer.setBackgroundColor(Theme.getColor(Theme.key_chat_messagePanelBackground));
        composer.setPadding(AndroidUtilities.dp(10), AndroidUtilities.dp(8), AndroidUtilities.dp(10), AndroidUtilities.dp(8));

        inputField = new EditText(context);
        inputField.setHint("Ask Gemini, OpenAI & Meta...");
        inputField.setHintTextColor(Theme.getColor(Theme.key_chat_messagePanelHint));
        inputField.setTextColor(Theme.getColor(Theme.key_chat_messagePanelText));
        inputField.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        inputField.setBackground(null);
        inputField.setMaxLines(5);
        inputField.setPadding(AndroidUtilities.dp(6), AndroidUtilities.dp(8), AndroidUtilities.dp(6), AndroidUtilities.dp(8));
        composer.addView(inputField, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, Gravity.CENTER_VERTICAL));

        FrameLayout sendButton = new FrameLayout(context);
        GradientDrawable sendBg = new GradientDrawable();
        sendBg.setShape(GradientDrawable.OVAL);
        sendBg.setColor(Theme.getColor(Theme.key_featuredStickers_addButton));
        sendButton.setBackground(sendBg);
        ImageView sendIcon = new ImageView(context);
        sendIcon.setImageResource(R.drawable.send_plane_24);
        sendIcon.setColorFilter(new PorterDuffColorFilter(Theme.getColor(Theme.key_featuredStickers_buttonText), PorterDuff.Mode.SRC_IN));
        sendButton.addView(sendIcon, LayoutHelper.createFrame(22, 22, Gravity.CENTER));
        sendButton.setContentDescription("Send");
        sendButton.setOnClickListener(v -> sendCurrentPrompt(context));
        composer.addView(sendButton, LayoutHelper.createLinear(40, 40, Gravity.BOTTOM, 8, 0, 0, 0));

        root.addView(composer, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        if (arguments != null) {
            String prefill = arguments.getString("prefill_prompt", "");
            if (!TextUtils.isEmpty(prefill)) {
                inputField.setText(prefill);
                inputField.setSelection(prefill.length());
            }
        }

        return fragmentView;
    }

    @Override
    public void onFragmentDestroy() {
        isDestroyed = true;
        super.onFragmentDestroy();
    }

    private void buildEmptyState(Context context) {
        emptyStateView = new LinearLayout(context);
        emptyStateView.setOrientation(LinearLayout.VERTICAL);
        emptyStateView.setGravity(Gravity.CENTER_HORIZONTAL);
        emptyStateView.setPadding(AndroidUtilities.dp(16), AndroidUtilities.dp(24), AndroidUtilities.dp(16), AndroidUtilities.dp(16));

        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(AndroidUtilities.dp(20), AndroidUtilities.dp(20), AndroidUtilities.dp(20), AndroidUtilities.dp(20));
        card.setBackground(makeCardBackground(Theme.getColor(Theme.key_windowBackgroundWhite), 16, Theme.getColor(Theme.key_divider)));

        ImageView icon = new ImageView(context);
        icon.setImageResource(R.drawable.input_ai);
        icon.setColorFilter(new PorterDuffColorFilter(Theme.getColor(Theme.key_featuredStickers_addButton), PorterDuff.Mode.SRC_IN));
        card.addView(icon, LayoutHelper.createLinear(42, 42, Gravity.CENTER_HORIZONTAL, 0, 0, 0, 10));

        TextView title = new TextView(context);
        title.setText("Multi-AI Study Hub");
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 17);
        title.setTypeface(AndroidUtilities.bold());
        title.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        title.setGravity(Gravity.CENTER);
        card.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 6));

        TextView desc = new TextView(context);
        desc.setText("Ask Google Gemini, OpenAI (ChatGPT), and Meta AI at the same time in \"All 3\" mode. Long-press any message or quiz in chat and tap \"Ask AI\".");
        desc.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        desc.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        desc.setGravity(Gravity.CENTER);
        card.addView(desc, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 12));

        emptyStatusView = new TextView(context);
        emptyStatusView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f);
        emptyStatusView.setGravity(Gravity.CENTER);
        emptyStatusView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        card.addView(emptyStatusView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 14));
        refreshEmptyStatus(context);

        TextView setupBtn = new TextView(context);
        setupBtn.setText("Configure AI API Keys");
        setupBtn.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        setupBtn.setTypeface(AndroidUtilities.bold());
        setupBtn.setTextColor(Theme.getColor(Theme.key_featuredStickers_buttonText));
        setupBtn.setGravity(Gravity.CENTER);
        setupBtn.setPadding(AndroidUtilities.dp(18), AndroidUtilities.dp(10), AndroidUtilities.dp(18), AndroidUtilities.dp(10));
        setupBtn.setBackground(makeCardBackground(Theme.getColor(Theme.key_featuredStickers_addButton), 20, 0));
        setupBtn.setOnClickListener(v -> QuizGramConfig.showAiKeysDialog(QuizGramAiActivity.this, () -> refreshEmptyStatus(context)));
        card.addView(setupBtn, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL, 0, 0, 0, 10));

        TextView credit = new TextView(context);
        credit.setText("Telegram for Keshav · Made by Keshav\nKeys remain stored locally on this phone only");
        credit.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11);
        credit.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        credit.setGravity(Gravity.CENTER);
        card.addView(credit, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        emptyStateView.addView(card, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        // Quick prompt buttons
        LinearLayout quickRow = new LinearLayout(context);
        quickRow.setOrientation(LinearLayout.HORIZONTAL);
        quickRow.addView(createQuickPromptChip(context, "Quiz tip (Hindi)", "SSC / UPSC जैसे exam के लिए तेज़ revision की 5 best tips बताओ।"),
                LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 0, 12, 6, 0));
        quickRow.addView(createQuickPromptChip(context, "Test MCQ", "Ask me 1 tricky General Knowledge MCQ with 4 options and wait for my answer."),
                LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 6, 12, 0, 0));
        emptyStateView.addView(quickRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
    }

    private TextView createQuickPromptChip(Context context, String label, String prompt) {
        TextView chip = new TextView(context);
        chip.setText(label);
        chip.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f);
        chip.setTypeface(AndroidUtilities.bold());
        chip.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4));
        chip.setGravity(Gravity.CENTER);
        chip.setPadding(AndroidUtilities.dp(10), AndroidUtilities.dp(10), AndroidUtilities.dp(10), AndroidUtilities.dp(10));
        chip.setBackground(makeCardBackground(Theme.getColor(Theme.key_windowBackgroundWhite), 12, Theme.getColor(Theme.key_divider)));
        chip.setOnClickListener(v -> {
            inputField.setText(prompt);
            inputField.setSelection(prompt.length());
        });
        return chip;
    }

    private void refreshEmptyStatus(Context context) {
        if (emptyStatusView == null) {
            return;
        }
        String g = QuizGramConfig.getGeminiKey(context).isEmpty() ? "○ Gemini" : "● Gemini";
        String o = QuizGramConfig.getOpenAiKey(context).isEmpty() ? "○ OpenAI" : "● OpenAI";
        String m = QuizGramConfig.getMetaKey(context).isEmpty() ? "○ Meta" : "● Meta";
        emptyStatusView.setText(g + "   ·   " + o + "   ·   " + m);
    }

    private void updateModeChips() {
        int activeBg = Theme.getColor(Theme.key_featuredStickers_addButton);
        int activeText = Theme.getColor(Theme.key_featuredStickers_buttonText);
        int inactiveBg = Theme.getColor(Theme.key_windowBackgroundGray);
        int inactiveText = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText);

        for (int i = 0; i < modeChips.length; i++) {
            TextView chip = modeChips[i];
            if (chip == null) continue;
            boolean active = (i == currentMode);
            chip.setBackground(makeCardBackground(active ? activeBg : inactiveBg, 16, 0));
            chip.setTextColor(active ? activeText : inactiveText);
        }
    }

    private void clearChat(Context context) {
        chatContainer.removeAllViews();
        lastUserPrompt = "";
        lastSummaryContext = "";
        buildEmptyState(context);
        chatContainer.addView(emptyStateView);
    }

    private void sendCurrentPrompt(Context context) {
        String prompt = inputField.getText().toString().trim();
        if (prompt.isEmpty()) {
            return;
        }
        inputField.setText("");

        if (emptyStateView != null && emptyStateView.getParent() != null) {
            chatContainer.removeView(emptyStateView);
        }

        addUserBubble(context, prompt);

        ArrayList<QuizGramAiClient.Provider> targets = new ArrayList<>();
        if (currentMode == QuizGramConfig.MODE_ALL) {
            targets.add(QuizGramAiClient.Provider.GEMINI);
            targets.add(QuizGramAiClient.Provider.OPENAI);
            targets.add(QuizGramAiClient.Provider.META);
        } else if (currentMode == QuizGramConfig.MODE_GEMINI) {
            targets.add(QuizGramAiClient.Provider.GEMINI);
        } else if (currentMode == QuizGramConfig.MODE_OPENAI) {
            targets.add(QuizGramAiClient.Provider.OPENAI);
        } else {
            targets.add(QuizGramAiClient.Provider.META);
        }

        final String history = lastSummaryContext;
        final StringBuilder firstAnswerHolder = new StringBuilder();
        lastUserPrompt = prompt;

        for (QuizGramAiClient.Provider provider : targets) {
            final TextView bodyView = addProviderCardPlaceholder(context, provider);
            final TextView metaView = (TextView) bodyView.getTag();
            QuizGramAiClient.askProvider(context, provider, prompt, history, result -> {
                if (isDestroyed) {
                    return;
                }
                String metaText = result.latencyMs > 0
                        ? String.format(Locale.US, "%s · %d ms", result.model, result.latencyMs)
                        : result.model;
                if (metaView != null) {
                    metaView.setText(metaText);
                }
                bodyView.setText(result.text);
                if (result.isError) {
                    bodyView.setTextColor(0xFFD32F2F);
                } else {
                    bodyView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
                    if (firstAnswerHolder.length() == 0) {
                        firstAnswerHolder.append(result.text);
                        String q = lastUserPrompt.length() > 300 ? lastUserPrompt.substring(0, 300) : lastUserPrompt;
                        String a = result.text.length() > 500 ? result.text.substring(0, 500) : result.text;
                        lastSummaryContext = "User: " + q + "\nAssistant (" + result.provider.label + "): " + a;
                    }
                }
                scrollToBottom();
            });
        }
        scrollToBottom();
    }

    private void addUserBubble(Context context, String prompt) {
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.RIGHT);
        row.setPadding(AndroidUtilities.dp(42), AndroidUtilities.dp(4), 0, AndroidUtilities.dp(6));

        TextView bubble = new TextView(context);
        bubble.setText(prompt);
        bubble.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14.5f);
        bubble.setTextIsSelectable(true);
        bubble.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        bubble.setPadding(AndroidUtilities.dp(14), AndroidUtilities.dp(10), AndroidUtilities.dp(14), AndroidUtilities.dp(10));
        bubble.setBackground(makeCardBackground(Theme.getColor(Theme.key_chat_outBubble), 14, 0));

        row.addView(bubble, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
        chatContainer.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
    }

    private TextView addProviderCardPlaceholder(Context context, QuizGramAiClient.Provider provider) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(AndroidUtilities.dp(14), AndroidUtilities.dp(10), AndroidUtilities.dp(14), AndroidUtilities.dp(10));
        card.setBackground(makeCardBackground(Theme.getColor(Theme.key_chat_inBubble), 14, Theme.getColor(Theme.key_divider)));

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        TextView badge = new TextView(context);
        badge.setText(provider.label);
        badge.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11);
        badge.setTypeface(AndroidUtilities.bold());
        badge.setTextColor(Color.WHITE);
        badge.setPadding(AndroidUtilities.dp(8), AndroidUtilities.dp(2), AndroidUtilities.dp(8), AndroidUtilities.dp(2));
        badge.setBackground(makeCardBackground(provider.accentColor, 8, 0));
        header.addView(badge, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));

        TextView meta = new TextView(context);
        meta.setText("Thinking...");
        meta.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11);
        meta.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        meta.setSingleLine(true);
        meta.setEllipsize(TextUtils.TruncateAt.END);
        header.addView(meta, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, Gravity.CENTER_VERTICAL, 8, 0, 8, 0));

        TextView body = new TextView(context);
        body.setText("Waiting for " + provider.label + "...");
        body.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        body.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        body.setTextIsSelectable(true);
        body.setTag(meta);

        ImageView copyBtn = new ImageView(context);
        copyBtn.setImageResource(R.drawable.msg_copy);
        copyBtn.setColorFilter(new PorterDuffColorFilter(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText), PorterDuff.Mode.SRC_IN));
        copyBtn.setPadding(AndroidUtilities.dp(4), AndroidUtilities.dp(4), AndroidUtilities.dp(4), AndroidUtilities.dp(4));
        copyBtn.setContentDescription("Copy answer");
        copyBtn.setOnClickListener(v -> {
            AndroidUtilities.addToClipboard(body.getText());
            Toast.makeText(context, provider.label + " answer copied", Toast.LENGTH_SHORT).show();
        });
        header.addView(copyBtn, LayoutHelper.createLinear(28, 28, Gravity.CENTER_VERTICAL));

        card.addView(header, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 6));
        card.addView(body, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        chatContainer.addView(card, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 12, 8));
        return body;
    }

    private void scrollToBottom() {
        if (scrollView == null) {
            return;
        }
        scrollView.post(() -> {
            if (scrollView != null && !isDestroyed) {
                scrollView.fullScroll(View.FOCUS_DOWN);
            }
        });
    }

    private static GradientDrawable makeCardBackground(int fillColor, int radiusDp, int strokeColor) {
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.RECTANGLE);
        gd.setCornerRadius(AndroidUtilities.dp(radiusDp));
        gd.setColor(fillColor);
        if (strokeColor != 0) {
            gd.setStroke(AndroidUtilities.dp(0.75f), strokeColor);
        }
        return gd;
    }
}
