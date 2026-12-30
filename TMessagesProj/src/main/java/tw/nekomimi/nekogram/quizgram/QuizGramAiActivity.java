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
import android.widget.HorizontalScrollView;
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

    private static final int MENU_PDF = 3;
    private static final int MENU_KEYS = 1;
    private static final int MENU_CLEAR = 2;

    private ScrollView scrollView;
    private LinearLayout chatContainer;
    private LinearLayout emptyStateView;
    private TextView emptyStatusView;
    private EditText inputField;
    private final TextView[] modeChips = new TextView[4];
    private final StringBuilder transcript = new StringBuilder();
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
        actionBar.setSubtitle("By Keshav Singh · Student Study Hub");
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                } else if (id == MENU_PDF) {
                    exportFullTranscriptPdf(context);
                } else if (id == MENU_KEYS) {
                    QuizGramAiEngines.showEnginesManagerDialog(QuizGramAiActivity.this, () -> refreshEmptyStatus(context));
                } else if (id == MENU_CLEAR) {
                    clearChat(context);
                }
            }
        });

        ActionBarMenu menu = actionBar.createMenu();
        menu.addItem(MENU_PDF, R.drawable.msg_download).setContentDescription("Export PDF");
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
        modeBar.setPadding(AndroidUtilities.dp(10), AndroidUtilities.dp(8), AndroidUtilities.dp(10), AndroidUtilities.dp(6));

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

        // Student study tool quick chips strip (always visible)
        HorizontalScrollView toolScroll = new HorizontalScrollView(context);
        toolScroll.setHorizontalScrollBarEnabled(false);
        toolScroll.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
        LinearLayout toolRow = new LinearLayout(context);
        toolRow.setOrientation(LinearLayout.HORIZONTAL);
        toolRow.setPadding(AndroidUtilities.dp(10), AndroidUtilities.dp(2), AndroidUtilities.dp(10), AndroidUtilities.dp(8));

        int accentBg = Theme.getColor(Theme.key_featuredStickers_addButton);
        int accentFg = Color.WHITE;
        int softBg = Theme.getColor(Theme.key_windowBackgroundGray);
        int softFg = Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4);
        int softBorder = Theme.getColor(Theme.key_divider);

        // Integrated BPSC TRE 4.0 offline app chip
        TextView bpscChip = new TextView(context);
        bpscChip.setText("BPSC 4.0");
        bpscChip.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11.5f);
        bpscChip.setTypeface(AndroidUtilities.bold());
        bpscChip.setTextColor(accentFg);
        bpscChip.setPadding(AndroidUtilities.dp(11), AndroidUtilities.dp(5), AndroidUtilities.dp(11), AndroidUtilities.dp(5));
        bpscChip.setBackground(makeCardBackground(accentBg, 14, 0));
        bpscChip.setOnClickListener(v -> presentFragment(new QuizGramBpscActivity()));
        toolRow.addView(bpscChip, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 0, 6, 0));

        // 40+ Page Notes PDF generator chip
        TextView notes40Chip = new TextView(context);
        notes40Chip.setText("40+p PDF");
        notes40Chip.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11.5f);
        notes40Chip.setTypeface(AndroidUtilities.bold());
        notes40Chip.setTextColor(accentFg);
        notes40Chip.setPadding(AndroidUtilities.dp(11), AndroidUtilities.dp(5), AndroidUtilities.dp(11), AndroidUtilities.dp(5));
        notes40Chip.setBackground(makeCardBackground(accentBg, 14, 0));
        notes40Chip.setOnClickListener(v -> startSeamless40PageNotes(context, inputField.getText().toString().trim()));
        toolRow.addView(notes40Chip, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 0, 6, 0));

        // Pomodoro Focus Timer chip
        TextView timerChip = new TextView(context);
        timerChip.setText("Timer");
        timerChip.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11.5f);
        timerChip.setTypeface(AndroidUtilities.bold());
        timerChip.setTextColor(softFg);
        timerChip.setPadding(AndroidUtilities.dp(11), AndroidUtilities.dp(5), AndroidUtilities.dp(11), AndroidUtilities.dp(5));
        timerChip.setBackground(makeCardBackground(softBg, 14, softBorder));
        timerChip.setOnClickListener(v -> QuizGramStudyHub.showPomodoroDialog(QuizGramAiActivity.this, null));
        toolRow.addView(timerChip, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 0, 6, 0));

        // Exam Countdown chip
        TextView cdChip = new TextView(context);
        String cdShort = QuizGramStudyHub.getExamCountdownShort(context);
        cdChip.setText(cdShort.isEmpty() ? "Countdown" : cdShort);
        cdChip.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11.5f);
        cdChip.setTypeface(AndroidUtilities.bold());
        cdChip.setTextColor(softFg);
        cdChip.setPadding(AndroidUtilities.dp(11), AndroidUtilities.dp(5), AndroidUtilities.dp(11), AndroidUtilities.dp(5));
        cdChip.setBackground(makeCardBackground(softBg, 14, softBorder));
        cdChip.setOnClickListener(v -> QuizGramStudyHub.showExamCountdownDialog(QuizGramAiActivity.this, () -> {
            String nextCd = QuizGramStudyHub.getExamCountdownShort(context);
            cdChip.setText(nextCd.isEmpty() ? "Countdown" : nextCd);
        }));
        toolRow.addView(cdChip, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 0, 6, 0));

        // Interactive Active Recall Flashcards chip
        TextView deckChip = new TextView(context);
        deckChip.setText("Flashcard Deck");
        deckChip.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11.5f);
        deckChip.setTypeface(AndroidUtilities.bold());
        deckChip.setTextColor(softFg);
        deckChip.setPadding(AndroidUtilities.dp(11), AndroidUtilities.dp(5), AndroidUtilities.dp(11), AndroidUtilities.dp(5));
        deckChip.setBackground(makeCardBackground(softBg, 14, softBorder));
        deckChip.setOnClickListener(v -> QuizGramStudyHub.showFlashcardsDialog(QuizGramAiActivity.this));
        toolRow.addView(deckChip, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 0, 6, 0));

        // 1-tap Revision Notebook chip
        TextView nbChip = new TextView(context);
        nbChip.setText("Notebook");
        nbChip.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11.5f);
        nbChip.setTypeface(AndroidUtilities.bold());
        nbChip.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4));
        nbChip.setPadding(AndroidUtilities.dp(10), AndroidUtilities.dp(5), AndroidUtilities.dp(10), AndroidUtilities.dp(5));
        nbChip.setBackground(makeCardBackground(Theme.getColor(Theme.key_windowBackgroundGray), 14, Theme.getColor(Theme.key_divider)));
        nbChip.setOnClickListener(v -> QuizGramStudyHub.showNotebookDialog(QuizGramAiActivity.this));
        toolRow.addView(nbChip, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 0, 6, 0));

        String[][] studyTools = {
                {"Short Notes", "Make concise, exam-ready bullet-point short notes on: "},
                {"5 MCQs", "Create 5 exam-level MCQs (with 4 options, correct answer & brief explanation) on: "},
                {"Explain Simply", "Explain this topic in very simple Hindi + English with a real-life example: "},
                {"Flashcards", "Create 6 Q&A revision flashcards on: "},
                {"Exam Summary", "Write a structured last-minute revision summary (key dates, formulas, facts) for: "},
                {"Formula Sheet", "List all important formulas/rules with short usage tips for: "}
        };
        for (int i = 0; i < studyTools.length; i++) {
            final String prefix = studyTools[i][1];
            TextView toolChip = new TextView(context);
            toolChip.setText(studyTools[i][0]);
            toolChip.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11.5f);
            toolChip.setTypeface(AndroidUtilities.bold());
            toolChip.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4));
            toolChip.setPadding(AndroidUtilities.dp(10), AndroidUtilities.dp(5), AndroidUtilities.dp(10), AndroidUtilities.dp(5));
            toolChip.setBackground(makeCardBackground(Theme.getColor(Theme.key_windowBackgroundGray), 14, Theme.getColor(Theme.key_divider)));
            toolChip.setOnClickListener(v -> {
                String existing = inputField.getText().toString().trim();
                String next = existing.isEmpty() ? prefix : prefix + existing;
                inputField.setText(next);
                inputField.setSelection(next.length());
            });
            toolRow.addView(toolChip, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, i == 0 ? 0 : 6, 0, 0, 0));
        }
        toolScroll.addView(toolRow);
        root.addView(toolScroll, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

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
        inputField.setHint("Ask topic, quiz, or tap a study mode...");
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
        emptyStateView.setPadding(AndroidUtilities.dp(14), AndroidUtilities.dp(20), AndroidUtilities.dp(14), AndroidUtilities.dp(16));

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
        title.setText("Student AI & PDF Notes Hub");
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 17);
        title.setTypeface(AndroidUtilities.bold());
        title.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        title.setGravity(Gravity.CENTER);
        card.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 6));

        TextView desc = new TextView(context);
        desc.setText("Ask Google Gemini, OpenAI & Meta simultaneously, use 1-tap study modes above (Notes, MCQs, Flashcards, Formulas), and export any answer directly as a clean A4 PDF to Downloads.");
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
        card.addView(setupBtn, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL, 0, 0, 0, 12));

        TextView credit = new TextView(context);
        credit.setText("Created & Maintained by Keshav Singh\nBuilt with dedication for fast, distraction-free study");
        credit.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11.5f);
        credit.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        credit.setGravity(Gravity.CENTER);
        card.addView(credit, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        emptyStateView.addView(card, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        // Quick prompt buttons
        LinearLayout quickRow = new LinearLayout(context);
        quickRow.setOrientation(LinearLayout.HORIZONTAL);
        quickRow.addView(createQuickPromptChip(context, "Revision Plan (Hindi)", "SSC / UPSC / Board exam के लिए 7-day smart revision plan और memory tricks बताओ।"),
                LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 0, 12, 6, 0));
        quickRow.addView(createQuickPromptChip(context, "5 Practice MCQs", "Give me 5 important General Knowledge MCQs with 4 options, correct answers, and short explanations."),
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
        transcript.setLength(0);
        lastUserPrompt = "";
        lastSummaryContext = "";
        buildEmptyState(context);
        chatContainer.addView(emptyStateView);
    }

    private void exportFullTranscriptPdf(Context context) {
        String content = transcript.toString().trim();
        if (content.isEmpty()) {
            Toast.makeText(context, "Ask a question first to export study PDF.", Toast.LENGTH_SHORT).show();
            return;
        }
        exportPdfAsync(context, "QuizGram Study Session", content, true);
    }

    private void exportPdfAsync(Context context, String title, String content, boolean openShareSheet) {
        Toast.makeText(context, "Generating PDF...", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            QuizGramPdfExporter.ExportResult res = QuizGramPdfExporter.exportTextToPdf(context, title, content);
            AndroidUtilities.runOnUIThread(() -> {
                if (res.success) {
                    Toast.makeText(context, "PDF saved: " + res.displayPath, Toast.LENGTH_LONG).show();
                    if (openShareSheet && res.uri != null) {
                        QuizGramPdfExporter.sharePdf(context, res.uri, title);
                    }
                } else {
                    Toast.makeText(context, "PDF error: " + res.error, Toast.LENGTH_LONG).show();
                }
            });
        }, "QuizGram-PDF").start();
    }

    private void startSeamless40PageNotes(Context context, String topic) {
        if (topic == null || topic.trim().isEmpty()) {
            Toast.makeText(context, "Type a topic first (e.g. Indian Constitution, Electrostatics), then tap 40+p Notes PDF.", Toast.LENGTH_LONG).show();
            return;
        }
        inputField.setText("");
        if (emptyStateView != null && emptyStateView.getParent() != null) {
            chatContainer.removeView(emptyStateView);
        }
        addUserBubble(context, topic);

        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(AndroidUtilities.dp(14), AndroidUtilities.dp(12), AndroidUtilities.dp(14), AndroidUtilities.dp(12));
        card.setBackground(makeCardBackground(Theme.getColor(Theme.key_chat_inBubble), 14, Theme.getColor(Theme.key_divider)));

        TextView titleView = new TextView(context);
        titleView.setText("40+ Page Study Notes PDF");
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f);
        titleView.setTypeface(AndroidUtilities.bold());
        titleView.setTextColor(0xFF2B6CB0);
        card.addView(titleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 4));

        TextView statusView = new TextView(context);
        statusView.setText("Preparing your complete study notes... (0%)");
        statusView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f);
        statusView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        card.addView(statusView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 6));

        android.widget.ProgressBar progressBar = new android.widget.ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setProgress(3);
        card.addView(progressBar, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 10, 0, 0, 0, 8));

        chatContainer.addView(card, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 12, 8));
        scrollToBottom();

        QuizGramLongNotesGenerator.generate40PageNotesAsync(context, topic, new QuizGramLongNotesGenerator.Listener() {
            @Override
            public void onProgress(int percent, String statusText) {
                if (isDestroyed) return;
                progressBar.setProgress(Math.max(1, Math.min(100, percent)));
                statusView.setText(statusText);
            }

            @Override
            public void onComplete(QuizGramPdfExporter.ExportResult result, int pageCount) {
                if (isDestroyed) return;
                if (result.success) {
                    progressBar.setProgress(100);
                    statusView.setText("Ready! " + pageCount + "-page Study Notes PDF saved to:\n" + result.displayPath);
                    statusView.setTextColor(0xFF0F766E);
                    TextView sharePdfBtn = new TextView(context);
                    sharePdfBtn.setText("Open / Share PDF");
                    sharePdfBtn.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f);
                    sharePdfBtn.setTypeface(AndroidUtilities.bold());
                    sharePdfBtn.setTextColor(Color.WHITE);
                    sharePdfBtn.setGravity(Gravity.CENTER);
                    sharePdfBtn.setPadding(AndroidUtilities.dp(14), AndroidUtilities.dp(8), AndroidUtilities.dp(14), AndroidUtilities.dp(8));
                    sharePdfBtn.setBackground(makeCardBackground(0xFF2B6CB0, 12, 0));
                    sharePdfBtn.setOnClickListener(v -> QuizGramPdfExporter.sharePdf(context, result.uri, topic));
                    card.addView(sharePdfBtn, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
                    Toast.makeText(context, pageCount + "-page Notes PDF saved to Downloads!", Toast.LENGTH_LONG).show();
                } else {
                    statusView.setText("Error: " + result.error);
                    statusView.setTextColor(0xFFD32F2F);
                }
                scrollToBottom();
            }
        });
    }

    private void sendCurrentPrompt(Context context) {
        String prompt = inputField.getText().toString().trim();
        if (prompt.isEmpty()) {
            return;
        }
        // Automatically generate seamless 40+ page PDF whenever user asks for notes
        if (QuizGramLongNotesGenerator.looksLikeNotesRequest(prompt)) {
            startSeamless40PageNotes(context, prompt);
            return;
        }
        inputField.setText("");

        if (emptyStateView != null && emptyStateView.getParent() != null) {
            chatContainer.removeView(emptyStateView);
        }

        addUserBubble(context, prompt);
        transcript.append("Q: ").append(prompt).append("\n\n");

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
        final String askedPrompt = prompt;
        lastUserPrompt = prompt;

        for (QuizGramAiClient.Provider provider : targets) {
            final TextView bodyView = addProviderCardPlaceholder(context, provider, askedPrompt);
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
                    transcript.append("[").append(result.provider.label).append("]\n")
                            .append(result.text).append("\n\n----------------------------------------\n\n");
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

    private TextView addProviderCardPlaceholder(Context context, QuizGramAiClient.Provider provider, String askedPrompt) {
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

        // Save to Revision Notebook pill button
        TextView saveBtn = new TextView(context);
        saveBtn.setText("★");
        saveBtn.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f);
        saveBtn.setTypeface(AndroidUtilities.bold());
        saveBtn.setTextColor(0xFFF59E0B);
        saveBtn.setPadding(AndroidUtilities.dp(6), AndroidUtilities.dp(2), AndroidUtilities.dp(6), AndroidUtilities.dp(2));
        saveBtn.setContentDescription("Save to Notebook");
        saveBtn.setOnClickListener(v -> {
            String answer = body.getText().toString().trim();
            if (answer.isEmpty() || answer.startsWith("Waiting for ")) return;
            String shortTitle = askedPrompt.length() > 42 ? askedPrompt.substring(0, 39) + "..." : askedPrompt;
            QuizGramStudyHub.saveNote(context, shortTitle, answer);
            Toast.makeText(context, "Saved to Revision Notebook!", Toast.LENGTH_SHORT).show();
        });
        header.addView(saveBtn, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_VERTICAL, 0, 0, 4, 0));

        // Save as PDF pill button
        TextView pdfBtn = new TextView(context);
        pdfBtn.setText("PDF");
        pdfBtn.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 10.5f);
        pdfBtn.setTypeface(AndroidUtilities.bold());
        pdfBtn.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4));
        pdfBtn.setPadding(AndroidUtilities.dp(8), AndroidUtilities.dp(3), AndroidUtilities.dp(8), AndroidUtilities.dp(3));
        pdfBtn.setBackground(makeCardBackground(Theme.getColor(Theme.key_windowBackgroundGray), 8, Theme.getColor(Theme.key_divider)));
        pdfBtn.setOnClickListener(v -> {
            String answer = body.getText().toString().trim();
            if (answer.isEmpty() || answer.startsWith("Waiting for ")) return;
            String doc = "Question:\n" + askedPrompt + "\n\nAnswer (" + provider.label + "):\n" + answer;
            exportPdfAsync(context, "QuizGram Notes · " + provider.label, doc, false);
        });
        header.addView(pdfBtn, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_VERTICAL, 0, 0, 6, 0));

        // Share PDF icon button
        ImageView shareBtn = new ImageView(context);
        shareBtn.setImageResource(R.drawable.msg_share);
        shareBtn.setColorFilter(new PorterDuffColorFilter(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText), PorterDuff.Mode.SRC_IN));
        shareBtn.setPadding(AndroidUtilities.dp(4), AndroidUtilities.dp(4), AndroidUtilities.dp(4), AndroidUtilities.dp(4));
        shareBtn.setContentDescription("Share PDF");
        shareBtn.setOnClickListener(v -> {
            String answer = body.getText().toString().trim();
            if (answer.isEmpty() || answer.startsWith("Waiting for ")) return;
            String doc = "Question:\n" + askedPrompt + "\n\nAnswer (" + provider.label + "):\n" + answer;
            exportPdfAsync(context, "QuizGram Notes · " + provider.label, doc, true);
        });
        header.addView(shareBtn, LayoutHelper.createLinear(28, 28, Gravity.CENTER_VERTICAL, 0, 0, 2, 0));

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
