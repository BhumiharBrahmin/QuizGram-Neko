package tw.nekomimi.nekogram.quizgram;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.util.TypedValue;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;

import tw.nekomimi.nekogram.NekoConfig;

/**
 * AyuGram-inspired Privacy, Ghost Mode & Anti-Delete Vault for QuizGram-Neko.
 * Created & integrated for Keshav Singh. All toggles are stored locally on device.
 */
public final class QuizGramPrivacy {

    private static final String PREFS = "quizgram_privacy";

    private static final String KEY_GHOST_MASTER = "ghost_master";
    private static final String KEY_DONT_READ = "dont_send_read";
    private static final String KEY_DONT_TYPING = "dont_send_typing";
    private static final String KEY_KEEP_OFFLINE = "keep_offline";
    private static final String KEY_HIDE_STORY_VIEWS = "hide_story_views";
    private static final String KEY_ALLOW_COPY_RESTRICTED = "allow_copy_restricted";
    private static final String KEY_HIDE_ADS = "hide_sponsored_ads";
    private static final String KEY_SAVE_DELETED = "save_deleted_messages";
    private static final String KEY_ALLOW_SCREENSHOTS = "allow_screenshots_everywhere";
    private static final String KEY_FRESH_RECONNECT = "fresh_reconnect_on_launch";
    private static final String KEY_DELETED_VAULT = "deleted_messages_vault_json";

    private static final int MAX_SAVED_DELETED = 200;

    // Zero-I/O volatile in-memory cache so hot paths (polls, messages, scrolling) never hit disk
    private static volatile boolean cacheLoaded = false;
    private static volatile boolean cGhost = false;
    private static volatile boolean cDontRead = false;
    private static volatile boolean cDontTyping = false;
    private static volatile boolean cKeepOffline = false;
    private static volatile boolean cHideStoryViews = false;
    private static volatile boolean cAllowCopyRestricted = true;
    private static volatile boolean cHideAds = true;
    private static volatile boolean cSaveDeleted = true;
    private static volatile boolean cAllowScreenshots = true;
    private static volatile boolean cFreshReconnect = true;

    private static final java.util.concurrent.ExecutorService vaultExecutor =
            java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "QuizGram-Vault");
                t.setDaemon(true);
                t.setPriority(Thread.MIN_PRIORITY);
                return t;
            });

    private static void ensureCache() {
        if (cacheLoaded) return;
        SharedPreferences p = getPrefs();
        if (p == null) return;
        cGhost = p.getBoolean(KEY_GHOST_MASTER, false);
        cDontRead = p.getBoolean(KEY_DONT_READ, false);
        cDontTyping = p.getBoolean(KEY_DONT_TYPING, false);
        cKeepOffline = p.getBoolean(KEY_KEEP_OFFLINE, false);
        cHideStoryViews = p.getBoolean(KEY_HIDE_STORY_VIEWS, false);
        cAllowCopyRestricted = p.getBoolean(KEY_ALLOW_COPY_RESTRICTED, true);
        cHideAds = p.getBoolean(KEY_HIDE_ADS, true);
        cSaveDeleted = p.getBoolean(KEY_SAVE_DELETED, true);
        cAllowScreenshots = p.getBoolean(KEY_ALLOW_SCREENSHOTS, true);
        cFreshReconnect = p.getBoolean(KEY_FRESH_RECONNECT, true);
        cacheLoaded = true;
    }

    private QuizGramPrivacy() {
    }

    private static SharedPreferences getPrefs() {
        Context ctx = ApplicationLoader.applicationContext;
        if (ctx == null) {
            return null;
        }
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static boolean isGhostMode() {
        ensureCache();
        return cGhost;
    }

    public static void setGhostMode(boolean enabled) {
        cGhost = enabled;
        cDontRead = enabled;
        cDontTyping = enabled;
        cKeepOffline = enabled;
        cHideStoryViews = enabled;
        cacheLoaded = true;
        SharedPreferences p = getPrefs();
        if (p == null) return;
        p.edit()
                .putBoolean(KEY_GHOST_MASTER, enabled)
                .putBoolean(KEY_DONT_READ, enabled)
                .putBoolean(KEY_DONT_TYPING, enabled)
                .putBoolean(KEY_KEEP_OFFLINE, enabled)
                .putBoolean(KEY_HIDE_STORY_VIEWS, enabled)
                .apply();
    }

    public static boolean isDontSendRead() {
        ensureCache();
        return cGhost || cDontRead;
    }

    public static void setDontSendRead(boolean v) {
        cDontRead = v;
        cacheLoaded = true;
        putBool(KEY_DONT_READ, v);
    }

    public static boolean isDontSendTyping() {
        ensureCache();
        return cGhost || cDontTyping;
    }

    public static void setDontSendTyping(boolean v) {
        cDontTyping = v;
        cacheLoaded = true;
        putBool(KEY_DONT_TYPING, v);
    }

    public static boolean isKeepOffline() {
        ensureCache();
        return cGhost || cKeepOffline;
    }

    public static void setKeepOffline(boolean v) {
        cKeepOffline = v;
        cacheLoaded = true;
        putBool(KEY_KEEP_OFFLINE, v);
    }

    public static boolean isHideStoryViews() {
        ensureCache();
        return cGhost || cHideStoryViews;
    }

    public static void setHideStoryViews(boolean v) {
        cHideStoryViews = v;
        cacheLoaded = true;
        putBool(KEY_HIDE_STORY_VIEWS, v);
    }

    public static boolean isAllowCopyRestricted() {
        ensureCache();
        return cAllowCopyRestricted;
    }

    public static void setAllowCopyRestricted(boolean v) {
        cAllowCopyRestricted = v;
        cacheLoaded = true;
        putBool(KEY_ALLOW_COPY_RESTRICTED, v);
    }

    public static boolean isHideAds() {
        ensureCache();
        return cHideAds;
    }

    public static void setHideAds(boolean v) {
        cHideAds = v;
        cacheLoaded = true;
        putBool(KEY_HIDE_ADS, v);
    }

    public static boolean isSaveDeleted() {
        ensureCache();
        return cSaveDeleted;
    }

    public static void setSaveDeleted(boolean v) {
        cSaveDeleted = v;
        cacheLoaded = true;
        putBool(KEY_SAVE_DELETED, v);
    }

    public static boolean isAllowScreenshots() {
        ensureCache();
        return cAllowScreenshots;
    }

    public static void setAllowScreenshots(boolean v) {
        cAllowScreenshots = v;
        cacheLoaded = true;
        putBool(KEY_ALLOW_SCREENSHOTS, v);
    }

    public static boolean isFreshReconnect() {
        ensureCache();
        return cFreshReconnect;
    }

    public static void setFreshReconnect(boolean v) {
        cFreshReconnect = v;
        cacheLoaded = true;
        putBool(KEY_FRESH_RECONNECT, v);
    }

    public static void killSwitchCloseApp(Activity activity) {
        try {
            if (QuizGramCallRecorder.isRecording()) {
                QuizGramCallRecorder.stopRecording(activity);
            }
        } catch (Throwable ignored) {
        }
        try {
            QuizGramCrashGuard.clearReports(activity);
        } catch (Throwable ignored) {
        }
        try {
            if (activity != null) {
                activity.finishAffinity();
            }
        } catch (Throwable ignored) {
        }
        try {
            android.os.Process.killProcess(android.os.Process.myPid());
        } catch (Throwable ignored) {
            System.exit(0);
        }
    }

    private static void putBool(String key, boolean value) {
        SharedPreferences p = getPrefs();
        if (p != null) {
            p.edit().putBoolean(key, value).apply();
        }
    }

    public static String getSummaryStatus() {
        int active = 0;
        if (isDontSendRead()) active++;
        if (isDontSendTyping()) active++;
        if (isKeepOffline()) active++;
        if (isHideStoryViews()) active++;
        if (isAllowCopyRestricted()) active++;
        if (isHideAds()) active++;
        if (isSaveDeleted()) active++;
        if (isAllowScreenshots()) active++;
        String ghost = isGhostMode() ? "GHOST ON" : "Ghost Off";
        return ghost + " · " + active + "/8 active · Vault: " + getDeletedCount();
    }

    // ---- Anti-Delete Local Vault ----

    public static void captureDeletedMessages(MessagesController mc, long dialogId, ArrayList<Integer> msgIds) {
        if (!isSaveDeleted() || mc == null || msgIds == null || msgIds.isEmpty()) {
            return;
        }
        final ArrayList<String[]> captured = new ArrayList<>();
        String chatTitle = null;
        String nowStr = null;
        try {
            for (int i = 0; i < msgIds.size(); i++) {
                Integer mid = msgIds.get(i);
                if (mid == null) continue;
                MessageObject obj = findCachedMessage(mc, dialogId, mid);
                if (obj == null || obj.messageOwner == null) continue;
                String text = obj.messageOwner.message;
                if (text == null || text.trim().isEmpty()) {
                    if (obj.messageOwner.media != null) {
                        text = "[Media: " + obj.messageOwner.media.getClass().getSimpleName() + "]";
                    } else {
                        continue;
                    }
                }
                if (chatTitle == null) chatTitle = resolveDialogName(mc, dialogId);
                if (nowStr == null) nowStr = new SimpleDateFormat("dd MMM, hh:mm a", Locale.US).format(new Date());
                captured.add(new String[]{
                        chatTitle,
                        text.length() > 1200 ? text.substring(0, 1200) + "..." : text,
                        nowStr
                });
            }
        } catch (Throwable ignored) {
        }
        if (captured.isEmpty()) return;
        vaultExecutor.execute(() -> {
            try {
                SharedPreferences p = getPrefs();
                if (p == null) return;
                JSONArray arr = new JSONArray(p.getString(KEY_DELETED_VAULT, "[]"));
                for (String[] row : captured) {
                    JSONObject item = new JSONObject();
                    item.put("chat", row[0]);
                    item.put("text", row[1]);
                    item.put("time", row[2]);
                    arr.put(item);
                }
                while (arr.length() > MAX_SAVED_DELETED) {
                    arr.remove(0);
                }
                p.edit().putString(KEY_DELETED_VAULT, arr.toString()).apply();
            } catch (Throwable ignored) {
            }
        });
    }

    private static MessageObject findCachedMessage(MessagesController mc, long dialogId, int msgId) {
        try {
            ArrayList<MessageObject> list = mc.dialogMessage.get(dialogId);
            if (list != null) {
                for (int i = 0; i < list.size(); i++) {
                    MessageObject m = list.get(i);
                    if (m != null && m.getId() == msgId) {
                        return m;
                    }
                }
            }
            MessageObject byId = mc.dialogMessagesByIds.get(msgId);
            if (byId != null) {
                return byId;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static String resolveDialogName(MessagesController mc, long dialogId) {
        try {
            if (dialogId < 0) {
                TLRPC.Chat chat = mc.getChat(-dialogId);
                if (chat != null && chat.title != null && !chat.title.isEmpty()) {
                    return chat.title;
                }
            } else {
                TLRPC.User user = mc.getUser(dialogId);
                if (user != null) {
                    String name = (user.first_name != null ? user.first_name : "") + " " + (user.last_name != null ? user.last_name : "");
                    name = name.trim();
                    if (!name.isEmpty()) return name;
                }
            }
        } catch (Throwable ignored) {
        }
        return "Chat " + dialogId;
    }

    public static int getDeletedCount() {
        try {
            SharedPreferences p = getPrefs();
            if (p == null) return 0;
            return new JSONArray(p.getString(KEY_DELETED_VAULT, "[]")).length();
        } catch (Throwable t) {
            return 0;
        }
    }

    public static void showDeletedVaultDialog(BaseFragment fragment) {
        if (fragment == null) return;
        Activity activity = fragment.getParentActivity();
        if (activity == null) return;

        final StringBuilder sb = new StringBuilder();
        int count = 0;
        try {
            SharedPreferences p = getPrefs();
            JSONArray arr = new JSONArray(p != null ? p.getString(KEY_DELETED_VAULT, "[]") : "[]");
            count = arr.length();
            for (int i = arr.length() - 1; i >= 0; i--) {
                JSONObject o = arr.getJSONObject(i);
                sb.append("🗑 ").append(o.optString("chat", "Chat"))
                        .append(" · ").append(o.optString("time", ""))
                        .append("\n").append(o.optString("text", ""))
                        .append("\n\n----------------------------------\n\n");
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
        tv.setText(count == 0
                ? "No deleted messages captured yet.\nWhen someone deletes a message from a loaded chat, QuizGram saves it here locally."
                : sb.toString());
        scroll.addView(tv);

        AlertDialog.Builder builder = new AlertDialog.Builder(activity);
        builder.setTitle("Deleted Messages Vault (" + count + ")");
        builder.setView(scroll);
        if (count > 0) {
            final String exportData = sb.toString();
            builder.setPositiveButton("Export PDF", (d, w) -> {
                Toast.makeText(activity, "Saving Deleted Vault PDF...", Toast.LENGTH_SHORT).show();
                new Thread(() -> {
                    QuizGramPdfExporter.ExportResult res = QuizGramPdfExporter.exportTextToPdf(activity, "QuizGram Deleted Messages", exportData);
                    AndroidUtilities.runOnUIThread(() ->
                            Toast.makeText(activity, res.success ? "Saved: " + res.displayPath : "Error: " + res.error, Toast.LENGTH_LONG).show());
                }).start();
            });
            builder.setNeutralButton("Clear Vault", (d, w) -> {
                SharedPreferences p = getPrefs();
                if (p != null) {
                    p.edit().putString(KEY_DELETED_VAULT, "[]").apply();
                }
                Toast.makeText(activity, "Deleted messages vault cleared.", Toast.LENGTH_SHORT).show();
            });
        }
        builder.setNegativeButton("Close", null);
        fragment.showDialog(builder.create());
    }

    public static void showPrivacyHubDialog(BaseFragment fragment, Runnable onChanged) {
        if (fragment == null) return;
        Activity activity = fragment.getParentActivity();
        if (activity == null) return;

        CharSequence[] items = {
                badge(isGhostMode()) + "  Master Ghost Mode (All Privacy ON/OFF)",
                badge(isDontSendRead()) + "  Don't Send Read Receipts (No Blue Ticks)",
                badge(isDontSendTyping()) + "  Don't Send Typing / Recording",
                badge(isKeepOffline()) + "  Stay Offline (Hide Online Status)",
                badge(isHideStoryViews()) + "  Hide Story Views (Anonymous View)",
                badge(isAllowCopyRestricted()) + "  Allow Copy/Forward Restricted Chats",
                badge(isAllowScreenshots()) + "  Allow Screenshots Everywhere (Secret Chats too)",
                badge(isHideAds()) + "  Hide Sponsored Ads",
                badge(isSaveDeleted()) + "  Anti-Delete (Save Deleted Messages)",
                badge(isFreshReconnect()) + "  Fresh Reconnect on Cold Launch (Quiz Boost)",
                "📂  Open Deleted Messages Vault (" + getDeletedCount() + ")",
                badge(NekoConfig.hideStories) + "  Hide Stories Bar",
                badge(NekoConfig.hideAllTab) + "  Hide 'All Chats' Folder Tab",
                badge(NekoConfig.disableNumberRounding) + "  Exact Counts (12,345 instead of 12K)"
        };

        AlertDialog.Builder builder = new AlertDialog.Builder(activity);
        builder.setTitle("Ghost Mode & Customization (AyuGram)");
        builder.setItems(items, (dialog, which) -> {
            switch (which) {
                case 0:
                    setGhostMode(!isGhostMode());
                    break;
                case 1:
                    setDontSendRead(!isDontSendRead());
                    break;
                case 2:
                    setDontSendTyping(!isDontSendTyping());
                    break;
                case 3:
                    setKeepOffline(!isKeepOffline());
                    break;
                case 4:
                    setHideStoryViews(!isHideStoryViews());
                    break;
                case 5:
                    setAllowCopyRestricted(!isAllowCopyRestricted());
                    break;
                case 6:
                    setAllowScreenshots(!isAllowScreenshots());
                    break;
                case 7:
                    setHideAds(!isHideAds());
                    break;
                case 8:
                    setSaveDeleted(!isSaveDeleted());
                    break;
                case 9:
                    setFreshReconnect(!isFreshReconnect());
                    break;
                case 10:
                    showDeletedVaultDialog(fragment);
                    return;
                case 11:
                    NekoConfig.toggleHideStories();
                    NotificationCenter.getInstance(UserConfig.selectedAccount).postNotificationName(NotificationCenter.storiesUpdated);
                    break;
                case 12:
                    NekoConfig.toggleHideAllTab();
                    NotificationCenter.getInstance(UserConfig.selectedAccount).postNotificationName(NotificationCenter.dialogFiltersUpdated);
                    break;
                case 13:
                    NekoConfig.toggleDisableNumberRounding();
                    break;
            }
            if (onChanged != null) {
                onChanged.run();
            }
            // Re-open hub so user can toggle multiple items effortlessly
            showPrivacyHubDialog(fragment, onChanged);
        });
        builder.setPositiveButton("Done", null);
        fragment.showDialog(builder.create());
    }

    private static String badge(boolean on) {
        return on ? "[ON ]" : "[OFF]";
    }
}
