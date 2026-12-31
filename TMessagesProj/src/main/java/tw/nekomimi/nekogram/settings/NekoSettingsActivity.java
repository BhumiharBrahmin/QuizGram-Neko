package tw.nekomimi.nekogram.settings;

import android.content.Context;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.BuildConfig;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.browser.Browser;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeBind;
import org.telegram.ui.Cells.SettingsSearchCell;
import org.telegram.ui.Components.ItemOptions;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.ScaleStateListAnimator;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.LauncherIconController;
import org.telegram.ui.ProfileActivity.SearchAdapter.SearchResult;
import org.telegram.ui.ThemeActivity;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import tw.nekomimi.nekogram.accessibility.AccessibilitySettingsActivity;
import tw.nekomimi.nekogram.helpers.CloudSettingsHelper;
import tw.nekomimi.nekogram.helpers.PasscodeHelper;
import tw.nekomimi.nekogram.helpers.remote.ConfigHelper;

public class NekoSettingsActivity extends BaseNekoSettingsActivity {

    private final List<ConfigHelper.News> newsList = new ArrayList<>();

    private final int quizGramAiRow = rowId++;
    private final int quizGramBpscRow = rowId++;
    private final int quizGramApiRow = rowId++;
    private final int quizGramHideDmRow = rowId++;
    private final int quizGramCacheLimitRow = rowId++;
    private final int quizGram120FpsRow = rowId++;
    private final int quizGramEditTabsRow = rowId++;
    private final int quizGramBottomTabsRow = rowId++;
    private final int quizGramFocusChatsRow = rowId++;
    private final int quizGramTimerRow = rowId++;
    private final int quizGramNotebookRow = rowId++;
    private final int quizGramCountdownRow = rowId++;
    private final int quizGramFlashcardsRow = rowId++;
    private final int quizGramRecorderRow = rowId++;
    private final int quizGramPrivacyRow = rowId++;
    private final int quizGramVaultRow = rowId++;
    private final int quizGramKillSwitchRow = rowId++;
    private final int quizGramSelectedOnlyRow = rowId++;
    private final int quizGramHomeHeaderRow = rowId++;
    private final int quizGramHideUnreadRow = rowId++;
    private final int quizGramBatterySaverRow = rowId++;
    private final int quizGramQuizBoostRow = rowId++;
    private final int quizGramQuizTunnelRow = rowId++;
    private final int quizGramGrayscaleRow = rowId++;
    private final int quizGramWarmTintRow = rowId++;
    private final int quizGramReadingRulerRow = rowId++;
    private final int generalRow = rowId++;
    private final int appearanceRow = rowId++;
    private final int chatRow = rowId++;
    private final int passcodeRow = rowId++;
    private final int experimentRow = rowId++;
    private final int accessibilityRow = rowId++;

    private final int channelRow = rowId++;
    private final int websiteRow = rowId++;
    private final int sourceCodeRow = rowId++;
    private final int translationRow = rowId++;
    private final int donateRow = rowId++;

    private final int sponsorRow = 100;

    private final ArrayList<SearchResult> searchArray = createSearchArray();
    private final ArrayList<CharSequence> resultNames = new ArrayList<>();
    private final ArrayList<SearchResult> searchResults = new ArrayList<>();
    private boolean searchWas;
    private Runnable searchRunnable;
    private String lastSearchString;

    private FrameLayout topView;

    @Override
    public View createView(Context context) {
        if (parentLayout != null && parentLayout.isRightLayout()) {
            simpleActionBar.setBackButtonImage(R.drawable.ic_ab_close);
        }
        topView = new FrameLayout(context);

        var logoContainer = new FrameLayout(context);
        var logoView = new ImageView(context);

        logoView.setImageResource(R.drawable.quizgram_icon_fg);
        logoView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        logoView.setClipToOutline(true);
        logoView.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View view, android.graphics.Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), AndroidUtilities.dp(22));
            }
        });
        ScaleStateListAnimator.apply(logoContainer);
        logoContainer.setOnClickListener(v -> {
            presentFragment(new ThemeActivity(ThemeActivity.THEME_TYPE_BASIC));
            AndroidUtilities.scrollToFragmentRow(getParentLayout(), "appIconSelectorRow");
        });
        logoContainer.addView(logoView, LayoutHelper.createFrame(90, 90, Gravity.CENTER_HORIZONTAL | Gravity.TOP, 0, 15, 0, 0));
        topView.addView(logoContainer, LayoutHelper.createFrame(120, 120, Gravity.CENTER_HORIZONTAL | Gravity.TOP, 0, 23 - 12, 0, 0));

        var titleView = new TextView(context);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 22);
        titleView.setTypeface(AndroidUtilities.bold());
        titleView.setGravity(Gravity.CENTER);
        titleView.setSingleLine();
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        titleView.setText("QuizGram");
        ThemeBind.textColor(titleView, Theme.key_windowBackgroundWhiteBlackText, resourcesProvider);
        topView.addView(titleView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL | Gravity.TOP, 0, 138.333f - 12, 0, 0));

        var subtitleView = new TextView(context);
        subtitleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        subtitleView.setGravity(Gravity.CENTER);
        subtitleView.setSingleLine();
        subtitleView.setEllipsize(TextUtils.TruncateAt.END);
        subtitleView.setText(String.format(Locale.US, "v%s (%d) · Created by Keshav Singh", BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE));
        ThemeBind.textColor(subtitleView, Theme.key_windowBackgroundWhiteGrayText, resourcesProvider);
        topView.addView(subtitleView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL | Gravity.TOP, 0, 168 - 12, 0, 0));

        var fragmentView = super.createView(context);

        var menu = simpleActionBar.createMenu();
        createSearchItem(menu, new ActionBarMenuItem.ActionBarMenuItemSearchListener() {

            @Override
            public void onSearchCollapse() {
                updateActionBarVisible();
                listView.adapter.update(true);
            }

            @Override
            public void onSearchExpand() {
                updateActionBarVisible();
                search("");
                listView.adapter.update(true);
            }

            @Override
            public void onTextChanged(EditText editText) {
                search(editText.getText().toString());
            }
        });
        var syncItem = menu.addItem(1, R.drawable.cloud_sync);
        syncItem.setContentDescription(LocaleController.getString(R.string.CloudConfig));
        CloudSettingsHelper.getInstance().addItems(this, syncItem);

        return fragmentView;
    }

    @Override
    protected boolean needActionBarPadding() {
        return false;
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        if (isSearchFieldVisible()) {
            items.add(UItem.asSpace(ActionBar.getCurrentActionBarHeight()));
            fillSearchItems(items);
            return;
        }

        items.add(UItem.asCustomShadow(topView, 200 - 12));

        items.add(UItem.asHeader("Study & Focus"));
        items.add(UItem.asButtonSubtext(quizGramAiRow, R.drawable.input_ai, "QuizGram AI", "Notes, PDF export & custom engines").slug("quizgram_ai"));
        items.add(UItem.asButtonSubtext(quizGramBpscRow, R.drawable.msg_saved, "BPSC TRE 4.0", "1,22,639 Qs · 47 YCT sets · 23 PDFs").slug("quizgram_bpsc"));
        items.add(UItem.asButtonSubtext(quizGramTimerRow, R.drawable.msg_autodelete, "Focus Mode", tw.nekomimi.nekogram.quizgram.QuizGramStudyHub.getStudyStatusSummary(getParentActivity())).slug("quizgram_timer"));
        items.add(UItem.asCheck(quizGramSelectedOnlyRow, "Selected Chats Only", "Hide all other chats immediately")
                .setChecked(tw.nekomimi.nekogram.quizgram.QuizGramStudyHub.isSelectedOnlyMode(getParentActivity()))
                .slug("quizgram_selected_only"));
        items.add(UItem.asButtonSubtext(quizGramFocusChatsRow, R.drawable.msg_groups, "Allowed Chats", tw.nekomimi.nekogram.quizgram.QuizGramStudyHub.getFocusAllowedSummary(getParentActivity())).slug("quizgram_focus_chats"));
        items.add(UItem.asButtonSubtext(quizGramCountdownRow, R.drawable.msg_autodelete, "Exam Target", tw.nekomimi.nekogram.quizgram.QuizGramStudyHub.getExamTitleWithDays(getParentActivity())).slug("quizgram_countdown"));
        items.add(UItem.asButtonSubtext(quizGramFlashcardsRow, R.drawable.msg_fave, "Flashcards", "Active recall from saved notes").slug("quizgram_flashcards"));
        items.add(UItem.asButtonSubtext(quizGramNotebookRow, R.drawable.msg_saved, "Revision Notebook", tw.nekomimi.nekogram.quizgram.QuizGramStudyHub.getSavedNotesCount(getParentActivity()) + " saved notes").slug("quizgram_notebook"));
        items.add(UItem.asShadow(null));

        items.add(UItem.asHeader("Appearance & Layout"));
        items.add(UItem.asButtonSubtext(quizGramHomeHeaderRow, R.drawable.msg_edit, "Home Header", tw.nekomimi.nekogram.quizgram.QuizGramStudyHub.getHeaderSummary(getParentActivity())).slug("quizgram_home_header"));
        items.add(UItem.asButtonSubtext(quizGramBottomTabsRow, R.drawable.msg_customize, "Bottom Navigation", "Show, hide or reorder tabs").slug("quizgram_bottom_tabs"));
        items.add(UItem.asButtonSubtext(quizGramEditTabsRow, R.drawable.msg_edit, "Folder Tab Names", "Rename any folder tab").slug("quizgram_edit_tabs"));
        items.add(UItem.asCheck(quizGramHideDmRow, "Hide Personal Chats", "Keep groups, channels, bots & Saved Messages")
                .setChecked(tw.nekomimi.nekogram.quizgram.QuizGramConfig.isHidePersonalChats(getParentActivity()))
                .slug("quizgram_hide_dm"));
        items.add(UItem.asCheck(quizGramHideUnreadRow, "Hide Unread Counts", "Hide unread badges on folders & chats")
                .setChecked(tw.nekomimi.nekogram.quizgram.QuizGramConfig.isHideUnreadCounts(getParentActivity()))
                .slug("quizgram_hide_unread"));
        items.add(UItem.asCheck(quizGramQuizBoostRow, "Live Quiz Boost", "Keep screen awake & defer background I/O")
                .setChecked(tw.nekomimi.nekogram.quizgram.QuizGramFocusVisuals.isQuizBoost(getParentActivity()))
                .slug("quizgram_quiz_boost"));
        items.add(UItem.asCheck(quizGramQuizTunnelRow, "Quiz Tunnel View", "Hide peripheral stories/clutter during quizzes")
                .setChecked(tw.nekomimi.nekogram.quizgram.QuizGramFocusVisuals.isQuizTunnelMode(getParentActivity()))
                .slug("quizgram_quiz_tunnel"));
        items.add(UItem.asCheck(quizGramGrayscaleRow, "Grayscale Study Mode", "Remove distracting colors (GPU accelerated)")
                .setChecked(tw.nekomimi.nekogram.quizgram.QuizGramFocusVisuals.isGrayscaleMode(getParentActivity()))
                .slug("quizgram_grayscale"));
        items.add(UItem.asCheck(quizGramWarmTintRow, "Warm Eye-Comfort Tint", "Soft amber blue-light filter for night study")
                .setChecked(tw.nekomimi.nekogram.quizgram.QuizGramFocusVisuals.isWarmTint(getParentActivity()))
                .slug("quizgram_warm_tint"));
        items.add(UItem.asCheck(quizGramReadingRulerRow, "PDF Reading Ruler", "Draggable focus line inside PDF viewer")
                .setChecked(tw.nekomimi.nekogram.quizgram.QuizGramFocusVisuals.isReadingRuler(getParentActivity()))
                .slug("quizgram_reading_ruler"));
        items.add(UItem.asShadow(null));

        items.add(UItem.asHeader("Privacy & Performance"));
        items.add(UItem.asButtonSubtext(quizGramPrivacyRow, R.drawable.msg_secret, "Ghost Mode & Privacy", tw.nekomimi.nekogram.quizgram.QuizGramPrivacy.getSummaryStatus()).slug("quizgram_privacy"));
        items.add(UItem.asButtonSubtext(quizGramVaultRow, R.drawable.msg_delete, "Deleted Messages", tw.nekomimi.nekogram.quizgram.QuizGramPrivacy.getDeletedCount() + " saved").slug("quizgram_vault"));
        items.add(UItem.asButtonSubtext(quizGramCacheLimitRow, R.drawable.msg_clear, "Cache Limit", tw.nekomimi.nekogram.quizgram.QuizGramCacheManager.getCacheStatusLabel(getParentActivity())).slug("quizgram_cache_limit"));
        items.add(UItem.asCheck(quizGram120FpsRow, "High Refresh Rate (up to 144 Hz)", "Use maximum display refresh rate")
                .setChecked(tw.nekomimi.nekogram.quizgram.QuizGramConfig.isForce120Fps(getParentActivity()))
                .slug("quizgram_120fps"));
        items.add(UItem.asCheck(quizGramBatterySaverRow, "Battery Saver", "Disable heavy preview blur & reduce wakeups")
                .setChecked(tw.nekomimi.nekogram.quizgram.QuizGramConfig.isBatterySaver(getParentActivity()))
                .slug("quizgram_battery_saver"));
        items.add(UItem.asButtonSubtext(quizGramRecorderRow, R.drawable.msg_calls, tw.nekomimi.nekogram.quizgram.QuizGramCallRecorder.isRecording() ? "Stop Recording" : "Audio Recorder", "Saves call & VC audio to Downloads").slug("quizgram_recorder"));
        items.add(UItem.asButtonSubtext(quizGramApiRow, R.drawable.msg_secret, "API Credentials", tw.nekomimi.nekogram.quizgram.QuizGramConfig.hasValidApiCredentials() ? "Configured" : "Set API ID & Hash").slug("quizgram_api"));
        items.add(UItem.asButtonSubtext(quizGramKillSwitchRow, R.drawable.msg_cancel, "Kill Switch", "Close app cleanly for a fresh start").slug("quizgram_kill"));
        items.add(UItem.asShadow("QuizGram · Created by Keshav Singh"));

        items.add(UItem.asButton(generalRow, R.drawable.msg_media, LocaleController.getString(R.string.General)).slug("general"));
        items.add(UItem.asButton(appearanceRow, R.drawable.msg_theme, LocaleController.getString(R.string.ChangeChannelNameColor2)).slug("appearance"));
        items.add(UItem.asButton(chatRow, R.drawable.msg_discussion, LocaleController.getString(R.string.Chat)).slug("chat"));
        if (!PasscodeHelper.isSettingsHidden()) {
            items.add(UItem.asButton(passcodeRow, R.drawable.msg_secret, LocaleController.getString(R.string.PasscodeNeko)).slug("passcode"));
        }
        items.add(UItem.asButton(experimentRow, R.drawable.msg_fave, LocaleController.getString(R.string.NotificationsOther)).slug("experiment"));
        if (BuildConfig.DEBUG || AndroidUtilities.isAccessibilityTouchExplorationEnabled()) {
            items.add(UItem.asButton(accessibilityRow, LocaleController.getString(R.string.AccessibilitySettings)).slug("accessibility"));
        }
        items.add(UItem.asShadow(null));

        items.add(UItem.asButton(channelRow, R.drawable.msg_channel, LocaleController.getString(R.string.OfficialChannel), "@" + LocaleController.getString(R.string.OfficialChannelUsername)).slug("channel"));
        items.add(UItem.asButton(websiteRow, R.drawable.msg_language, LocaleController.getString(R.string.OfficialSite), "nekogram.app").slug("website"));
        items.add(UItem.asButton(sourceCodeRow, R.drawable.msg_link, LocaleController.getString(R.string.ViewSourceCode), "QuizGram-Neko").slug("sourceCode"));
        items.add(UItem.asButtonSubtext(translationRow, R.drawable.msg_translate, LocaleController.getString(R.string.Translation), LocaleController.getString(R.string.TranslationAbout)).slug("translation"));
        items.add(UItem.asButtonSubtext(donateRow, R.drawable.msg_input_like, LocaleController.getString(R.string.Donate), LocaleController.getString(R.string.DonateAbout)).slug("donate"));
        items.add(UItem.asShadow("App Developer & Designer: Keshav Singh · Based on Nekogram"));

        newsList.clear();
        newsList.addAll(ConfigHelper.getNewsForSettings());
        if (!newsList.isEmpty()) {
            var newsId = 0;
            for (var news : newsList) {
                items.add(TextDetailSettingsCellFactory.of(sponsorRow + newsId++, news.title, news.summary));
            }
            items.add(UItem.asShadow(null));
        }
    }

    @Override
    protected void onItemClick(UItem item, View view, int position, float x, float y) {
        if (item.instanceOf(SettingsSearchCell.Factory.class)) {
            if (item.object instanceof SearchResult r) {
                r.open(null);
            }
            return;
        }
        var id = item.id;
        if (id == quizGramAiRow) {
            presentFragment(new tw.nekomimi.nekogram.quizgram.QuizGramAiActivity());
        } else if (id == quizGramBpscRow) {
            presentFragment(new tw.nekomimi.nekogram.quizgram.QuizGramBpscActivity());
        } else if (id == quizGramApiRow) {
            tw.nekomimi.nekogram.quizgram.QuizGramConfig.showApiCredentialsDialog(this, () -> listView.adapter.update(true));
        } else if (id == quizGramHideDmRow) {
            boolean next = !tw.nekomimi.nekogram.quizgram.QuizGramConfig.isHidePersonalChats(getParentActivity());
            tw.nekomimi.nekogram.quizgram.QuizGramConfig.setHidePersonalChats(getParentActivity(), next);
            listView.adapter.update(true);
        } else if (id == quizGramHideUnreadRow) {
            boolean next = !tw.nekomimi.nekogram.quizgram.QuizGramConfig.isHideUnreadCounts(getParentActivity());
            tw.nekomimi.nekogram.quizgram.QuizGramConfig.setHideUnreadCounts(getParentActivity(), next);
            org.telegram.messenger.NotificationCenter.getInstance(currentAccount).postNotificationName(org.telegram.messenger.NotificationCenter.dialogFiltersUpdated);
            org.telegram.messenger.NotificationCenter.getInstance(currentAccount).postNotificationName(org.telegram.messenger.NotificationCenter.dialogsNeedReload);
            listView.adapter.update(true);
        } else if (id == quizGramCacheLimitRow) {
            tw.nekomimi.nekogram.quizgram.QuizGramConfig.showCacheLimitDialog(this, () -> listView.adapter.update(true));
        } else if (id == quizGram120FpsRow) {
            boolean next = !tw.nekomimi.nekogram.quizgram.QuizGramConfig.isForce120Fps(getParentActivity());
            tw.nekomimi.nekogram.quizgram.QuizGramConfig.setForce120Fps(getParentActivity(), next);
            listView.adapter.update(true);
        } else if (id == quizGramBatterySaverRow) {
            boolean next = !tw.nekomimi.nekogram.quizgram.QuizGramConfig.isBatterySaver(getParentActivity());
            tw.nekomimi.nekogram.quizgram.QuizGramConfig.setBatterySaver(getParentActivity(), next);
            listView.adapter.update(true);
        } else if (id == quizGramQuizBoostRow) {
            boolean next = !tw.nekomimi.nekogram.quizgram.QuizGramFocusVisuals.isQuizBoost(getParentActivity());
            tw.nekomimi.nekogram.quizgram.QuizGramFocusVisuals.setQuizBoost(getParentActivity(), next);
            listView.adapter.update(true);
        } else if (id == quizGramQuizTunnelRow) {
            boolean next = !tw.nekomimi.nekogram.quizgram.QuizGramFocusVisuals.isQuizTunnelMode(getParentActivity());
            tw.nekomimi.nekogram.quizgram.QuizGramFocusVisuals.setQuizTunnelMode(getParentActivity(), next);
            org.telegram.messenger.NotificationCenter.getInstance(currentAccount).postNotificationName(org.telegram.messenger.NotificationCenter.dialogsNeedReload);
            listView.adapter.update(true);
        } else if (id == quizGramGrayscaleRow) {
            boolean next = !tw.nekomimi.nekogram.quizgram.QuizGramFocusVisuals.isGrayscaleMode(getParentActivity());
            tw.nekomimi.nekogram.quizgram.QuizGramFocusVisuals.setGrayscaleMode(getParentActivity(), next);
            listView.adapter.update(true);
        } else if (id == quizGramWarmTintRow) {
            boolean next = !tw.nekomimi.nekogram.quizgram.QuizGramFocusVisuals.isWarmTint(getParentActivity());
            tw.nekomimi.nekogram.quizgram.QuizGramFocusVisuals.setWarmTint(getParentActivity(), next);
            listView.adapter.update(true);
        } else if (id == quizGramReadingRulerRow) {
            boolean next = !tw.nekomimi.nekogram.quizgram.QuizGramFocusVisuals.isReadingRuler(getParentActivity());
            tw.nekomimi.nekogram.quizgram.QuizGramFocusVisuals.setReadingRuler(getParentActivity(), next);
            listView.adapter.update(true);
        } else if (id == quizGramEditTabsRow) {
            tw.nekomimi.nekogram.quizgram.QuizGramConfig.showFolderTabsPickerDialog(this, () -> listView.adapter.update(true));
        } else if (id == quizGramBottomTabsRow) {
            tw.nekomimi.nekogram.quizgram.QuizGramConfig.showBottomTabsEditorDialog(this, null);
        } else if (id == quizGramFocusChatsRow) {
            tw.nekomimi.nekogram.quizgram.QuizGramStudyHub.showFocusAllowedChatsDialog(this, currentAccount, () -> listView.adapter.update(true));
        } else if (id == quizGramTimerRow) {
            tw.nekomimi.nekogram.quizgram.QuizGramStudyHub.showPomodoroDialog(this, () -> listView.adapter.update(true));
        } else if (id == quizGramNotebookRow) {
            tw.nekomimi.nekogram.quizgram.QuizGramStudyHub.showNotebookDialog(this);
        } else if (id == quizGramCountdownRow) {
            tw.nekomimi.nekogram.quizgram.QuizGramStudyHub.showExamCountdownDialog(this, () -> listView.adapter.update(true));
        } else if (id == quizGramFlashcardsRow) {
            tw.nekomimi.nekogram.quizgram.QuizGramStudyHub.showFlashcardsDialog(this);
        } else if (id == quizGramPrivacyRow) {
            tw.nekomimi.nekogram.quizgram.QuizGramPrivacy.showPrivacyHubDialog(this, () -> listView.adapter.update(true));
        } else if (id == quizGramVaultRow) {
            tw.nekomimi.nekogram.quizgram.QuizGramPrivacy.showDeletedVaultDialog(this);
        } else if (id == quizGramKillSwitchRow) {
            tw.nekomimi.nekogram.quizgram.QuizGramPrivacy.killSwitchCloseApp(getParentActivity());
        } else if (id == quizGramSelectedOnlyRow) {
            tw.nekomimi.nekogram.quizgram.QuizGramStudyHub.toggleSelectedOnlyMode(getParentActivity());
            listView.adapter.update(true);
        } else if (id == quizGramHomeHeaderRow) {
            tw.nekomimi.nekogram.quizgram.QuizGramStudyHub.showHeaderStudioDialog(this, () -> listView.adapter.update(true));
        } else if (id == quizGramRecorderRow) {
            android.app.Activity act = getParentActivity();
            if (tw.nekomimi.nekogram.quizgram.QuizGramCallRecorder.isRecording()) {
                tw.nekomimi.nekogram.quizgram.QuizGramCallRecorder.stopRecording(act);
            } else if (act != null && androidx.core.content.ContextCompat.checkSelfPermission(act, android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                androidx.core.app.ActivityCompat.requestPermissions(act, new String[]{android.Manifest.permission.RECORD_AUDIO}, tw.nekomimi.nekogram.quizgram.QuizGramCallRecorder.REQUEST_CODE_AUDIO);
                android.widget.Toast.makeText(act, "Allow microphone permission, then tap again.", android.widget.Toast.LENGTH_SHORT).show();
            } else {
                tw.nekomimi.nekogram.quizgram.QuizGramCallRecorder.startRecording(act);
            }
            listView.adapter.update(true);
        } else if (id == chatRow) {
            presentFragment(new NekoChatSettingsActivity());
        } else if (id == generalRow) {
            presentFragment(new NekoGeneralSettingsActivity());
        } else if (id == appearanceRow) {
            presentFragment(new NekoAppearanceSettingsActivity());
        } else if (id == passcodeRow) {
            presentFragment(new NekoPasscodeSettingsActivity());
        } else if (id == experimentRow) {
            presentFragment(new NekoExperimentalSettingsActivity());
        } else if (id == accessibilityRow) {
            presentFragment(new AccessibilitySettingsActivity());
        } else if (id == channelRow) {
            getMessagesController().openByUserName(LocaleController.getString(R.string.OfficialChannelUsername), this, 1);
        } else if (id == donateRow) {
            presentFragment(new NekoDonateActivity());
        } else if (id == translationRow) {
            Browser.openUrl(getParentActivity(), "https://neko.crowdin.com/nekogram");
        } else if (id == websiteRow) {
            Browser.openUrl(getParentActivity(), "https://nekogram.app");
        } else if (id == sourceCodeRow) {
            Browser.openUrl(getParentActivity(), "https://github.com/BhumiharBrahmin/QuizGram-Neko");
        } else if (id >= sponsorRow) {
            var news = newsList.get(id - sponsorRow);
            Browser.openUrl(getParentActivity(), news.url);
        }
    }

    @Override
    protected boolean onItemLongClick(UItem item, View view, int position, float x, float y) {
        var id = item.id;
        if (id >= sponsorRow) {
            var news = newsList.get(id - sponsorRow);
            if (news.id != null) {
                ItemOptions.makeOptions(this, view)
                        .setScrimViewBackground(listView.getClipBackground(view))
                        .add(R.drawable.msg_cancel, LocaleController.getString(R.string.Hide), () -> {
                            ConfigHelper.removeNews(news.id);
                            listView.adapter.update(true);
                        })
                        .setMinWidth(190)
                        .show();
                return true;
            }
        }
        return super.onItemLongClick(item, view, position, x, y);
    }

    @Override
    protected String getActionBarTitle() {
        return LocaleController.getString(R.string.NekoSettings);
    }

    @Override
    protected String getKey() {
        return "";
    }

    private static BaseNekoSettingsActivity createFragment(int icon) {
        if (icon == R.drawable.msg_media) {
            return new NekoGeneralSettingsActivity();
        } else if (icon == R.drawable.msg_theme) {
            return new NekoAppearanceSettingsActivity();
        } else if (icon == R.drawable.msg_discussion) {
            return new NekoChatSettingsActivity();
        } else if (icon == R.drawable.msg_fave) {
            return new NekoExperimentalSettingsActivity();
        }
        return new NekoSettingsActivity();
    }

    private ArrayList<SearchResult> createSearchArray() {
        var searchResultList = new ArrayList<SearchResult>();
        var icons = new int[]{
                R.drawable.msg_media,
                R.drawable.msg_theme,
                R.drawable.msg_discussion,
                R.drawable.msg_fave,
        };
        for (var i = 0; i < icons.length; i++) {
            var icon = icons[i];
            var fragment = createFragment(icon);
            var items = new ArrayList<UItem>();
            fragment.fillItems(items, null);
            var fragmentTitle = fragment.getActionBarTitle();
            String headerText = null;
            for (var item : items) {
                if (item.viewType == UniversalAdapter.VIEW_TYPE_HEADER) {
                    headerText = item.text.toString();
                    continue;
                } else if (item.viewType == UniversalAdapter.VIEW_TYPE_SHADOW) {
                    headerText = null;
                    continue;
                }
                if (TextUtils.isEmpty(item.slug)) continue;
                searchResultList.add(new SearchResult(i * 1000 + item.id, item.text.toString(), null, fragmentTitle, fragmentTitle.equals(headerText) ? null : headerText, icon, () -> {
                    var fragment1 = createFragment(icon);
                    presentFragment(fragment1);
                    fragment1.scrollToRow(item.slug, null);
                }));
            }
            searchResultList.add(new SearchResult(10000 + i, fragmentTitle, icon, () -> presentFragment(fragment)));
        }
        searchResultList.add(new SearchResult(8000, LocaleController.getString(R.string.EmojiUseDefault), null, LocaleController.getString(R.string.Chat), LocaleController.getString(R.string.EmojiSets), R.drawable.msg_theme, () -> {
            var fragment = new NekoEmojiSettingsActivity();
            presentFragment(fragment);
            fragment.scrollToRow("useSystemEmoji", null);
        }));

        searchResultList.add(new SearchResult(20000, LocaleController.getString(R.string.OfficialChannel), "@" + LocaleController.getString(R.string.OfficialChannelUsername), R.drawable.msg2_help, () -> getMessagesController().openByUserName(LocaleController.getString(R.string.OfficialChannelUsername), this, 1)));
        searchResultList.add(new SearchResult(20001, LocaleController.getString(R.string.OfficialSite), "nekogram.app", R.drawable.msg2_help, () -> Browser.openUrl(getParentActivity(), "https://nekogram.app")));
        searchResultList.add(new SearchResult(20002, LocaleController.getString(R.string.ViewSourceCode), "GitHub", R.drawable.msg2_help, () -> Browser.openUrl(getParentActivity(), "https://github.com/Nekogram/Nekogram")));
        searchResultList.add(new SearchResult(20003, LocaleController.getString(R.string.Translation), LocaleController.getString(R.string.TranslationAbout), R.drawable.msg2_help, () -> Browser.openUrl(getParentActivity(), "https://neko.crowdin.com/nekogram")));
        searchResultList.add(new SearchResult(20004, LocaleController.getString(R.string.Donate), LocaleController.getString(R.string.DonateAbout), R.drawable.msg2_help, () -> presentFragment(new NekoDonateActivity())));

        return searchResultList;
    }

    private void fillSearchItems(ArrayList<UItem> items) {
        if (searchWas) {
            for (int i = 0; i < searchResults.size(); i++) {
                items.add(SettingsSearchCell.Factory.of(resultNames.get(i), searchResults.get(i)));
            }
            if (!searchResults.isEmpty()) items.add(UItem.asShadow(null));
        }
    }

    private void search(String text) {
        lastSearchString = text;
        if (searchRunnable != null) {
            Utilities.searchQueue.cancelRunnable(searchRunnable);
            searchRunnable = null;
        }
        if (TextUtils.isEmpty(text)) {
            searchWas = false;
            searchResults.clear();
            resultNames.clear();
            listView.adapter.update(true);
            return;
        }
        Utilities.searchQueue.postRunnable(searchRunnable = () -> {
            var results = new ArrayList<SearchResult>();
            var names = new ArrayList<CharSequence>();
            var lowerQuery = text.toLowerCase();
            for (var result : searchArray) {
                var title = result.searchTitle.toLowerCase();
                var index = title.indexOf(lowerQuery);
                var matchLen = lowerQuery.length();
                if (index < 0) continue;
                var ssb = new SpannableStringBuilder(result.searchTitle);
                ssb.setSpan(new ForegroundColorSpan(getThemedColor(Theme.key_windowBackgroundWhiteBlueText4)), index, Math.min(index + matchLen, ssb.length()), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                results.add(result);
                names.add(ssb);
            }

            AndroidUtilities.runOnUIThread(() -> {
                if (!text.equals(lastSearchString)) {
                    return;
                }
                searchWas = true;
                searchResults.clear();
                resultNames.clear();
                searchResults.addAll(results);
                resultNames.addAll(names);
                listView.adapter.update(true);
            });
        }, 300);
    }
}
