package tw.nekomimi.nekogram.quizgram;

import android.annotation.SuppressLint;
import android.app.Dialog;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.R;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarMenu;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.DialogsActivity;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/**
 * Integrated offline BPSC TRE 4.0 (TGT 9-10) study hub hosting:
 *  1) BPSC 4.0 Notes & Mock Tests (index.html — 1,986 offline questions & 23 PDFs)
 *  2) All Exam SST Question Bank (all_exam_sst.html.gz — streamed via GZIPInputStream)
 * Served from virtual HTTPS origin https://bpsctre.appassets.local/ for zero CORS issues.
 */
public class QuizGramBpscActivity extends BaseFragment {

    private static final String VIRTUAL_HOST = "bpsctre.appassets.local";
    private static final String VIRTUAL_ORIGIN = "https://" + VIRTUAL_HOST;
    private static final String URL_BPSC = VIRTUAL_ORIGIN + "/index.html";
    private static final String URL_SST = VIRTUAL_ORIGIN + "/all_exam_sst.html";
    private static final String ASSET_PREFIX = "bpsc_app/";

    private static final int MENU_SHARE = 1;
    private static final int MENU_FULLSCREEN = 2;

    private FrameLayout rootContainer;
    private FrameLayout webContainer;
    private WebView webView;
    private Dialog fullscreenDialog;
    private boolean isFullscreen = false;
    private int activeSection = 0; // 0 = BPSC 4.0, 1 = All Exam SST

    private TextView tabBpsc;
    private TextView tabSst;

    private static final String SHARE_INJECT_JS =
            "(function(){"
            + "if(window.__qgShareInstalled) return;"
            + "window.__qgShareInstalled = true;"
            + "window.__qgExtractQuestion = function(){"
            + "  var sel = (window.getSelection ? window.getSelection().toString() : '').trim();"
            + "  var card = document.querySelector('.question-card, .q-card');"
            + "  if(card){"
            + "    var out = [];"
            + "    var qt = card.querySelector('.question-text, .q-text');"
            + "    if(qt) out.push(qt.innerText.replace(/\\s+/g,' ').trim());"
            + "    var opts = card.querySelectorAll('.options-list .option-btn:not(.option-btn--e), .option');"
            + "    if(opts && opts.length){"
            + "      out.push('');"
            + "      opts.forEach(function(b){"
            + "        var k = b.querySelector('.omr-bubble');"
            + "        var l = b.querySelector('.option-label');"
            + "        if(k && l) out.push('(' + k.innerText.trim() + ') ' + l.innerText.replace(/\\s+/g,' ').trim());"
            + "        else out.push(b.innerText.replace(/\\s+/g,' ').trim());"
            + "      });"
            + "    }"
            + "    var exp = card.querySelector('.explanation-box, .explanation');"
            + "    if(exp){"
            + "      var st = exp.querySelector('strong');"
            + "      if(st) out.push('\\n' + st.innerText.trim());"
            + "      var ps = exp.querySelectorAll('p');"
            + "      if(ps && ps.length && ps[0].innerText.trim()) out.push(ps[0].innerText.trim());"
            + "    }"
            + "    if(out.length){"
            + "      out.push('\\n— BPSC TRE 4.0 · QuizGram by Keshav Singh');"
            + "      return out.join('\\n');"
            + "    }"
            + "  }"
            + "  if(sel) return sel + '\\n\\n— BPSC TRE 4.0 · QuizGram by Keshav Singh';"
            + "  var h = document.querySelector('h1, h2, .section-title');"
            + "  var t = h ? h.innerText.trim() : 'BPSC TRE 4.0 तैयारी';"
            + "  return t + '\\n— BPSC TRE 4.0 · QuizGram by Keshav Singh';"
            + "};"
            + "function attachBtn(){"
            + "  var card = document.querySelector('.question-card');"
            + "  if(!card || card.querySelector('.qg-share-q-btn')) return;"
            + "  var bm = card.querySelector('#bookmarkQBtn');"
            + "  if(!bm || !bm.parentElement) return;"
            + "  var btn = document.createElement('button');"
            + "  btn.type = 'button';"
            + "  btn.className = 'icon-btn qg-share-q-btn';"
            + "  btn.title = 'Telegram पर शेयर करें';"
            + "  btn.setAttribute('aria-label', 'Telegram पर शेयर करें');"
            + "  btn.style.fontSize = '1.05rem';"
            + "  btn.style.color = 'var(--accent, #c24a24)';"
            + "  btn.textContent = '📤';"
            + "  btn.addEventListener('click', function(e){"
            + "    e.stopPropagation();"
            + "    try{"
            + "      var txt = window.__qgExtractQuestion();"
            + "      if(window.QuizGramBpsc && window.QuizGramBpsc.shareQuestion){"
            + "        window.QuizGramBpsc.shareQuestion(txt);"
            + "      }"
            + "    }catch(err){}"
            + "  });"
            + "  bm.parentElement.insertBefore(btn, bm);"
            + "}"
            + "attachBtn();"
            + "var obs = new MutationObserver(attachBtn);"
            + "obs.observe(document.body || document.documentElement, {childList:true, subtree:true});"
            + "})();";

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle("BPSC TRE 4.0 · Study Hub");
        actionBar.setSubtitle("1,22,639 Qs · Notes, Mocks & SST Bank");

        ActionBarMenu menu = actionBar.createMenu();
        menu.addItem(MENU_SHARE, R.drawable.msg_share).setContentDescription("Share question");
        menu.addItem(MENU_FULLSCREEN, R.drawable.msg_expand).setContentDescription("Full screen");

        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    if (webView != null && webView.canGoBack()) {
                        webView.goBack();
                    } else {
                        finishFragment();
                    }
                } else if (id == MENU_SHARE) {
                    triggerShareFromWebView();
                } else if (id == MENU_FULLSCREEN) {
                    toggleFullscreen(context);
                }
            }
        });

        LinearLayout outer = new LinearLayout(context);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));

        // Integrated sleek 2-section segmented switcher
        LinearLayout switcher = new LinearLayout(context);
        switcher.setOrientation(LinearLayout.HORIZONTAL);
        switcher.setPadding(AndroidUtilities.dp(10), AndroidUtilities.dp(6), AndroidUtilities.dp(10), AndroidUtilities.dp(6));
        switcher.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));

        tabBpsc = makeSectionTab(context, "BPSC 4.0 · Notes & Mocks", () -> switchSection(0));
        tabSst = makeSectionTab(context, "All Exam SST (1,22,639 Qs)", () -> switchSection(1));
        switcher.addView(tabBpsc, LayoutHelper.createLinear(0, 34, 1f, 0, 0, 4, 0));
        switcher.addView(tabSst, LayoutHelper.createLinear(0, 34, 1f, 4, 0, 0, 0));
        outer.addView(switcher, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        View divider = new View(context);
        divider.setBackgroundColor(Theme.getColor(Theme.key_divider));
        outer.addView(divider, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 1));

        webContainer = new FrameLayout(context);
        webContainer.setBackgroundColor(Color.WHITE);
        outer.addView(webContainer, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 0, 1f));

        rootContainer = new FrameLayout(context);
        rootContainer.addView(outer, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        fragmentView = rootContainer;

        webView = new WebView(context);
        webView.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        webView.setBackgroundColor(Color.WHITE);
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setAllowFileAccess(true);
        settings.setAllowContentAccess(true);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(false);
        settings.setTextZoom(100);
        settings.setSupportZoom(false);
        settings.setBuiltInZoomControls(false);
        settings.setDisplayZoomControls(false);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);

        webView.addJavascriptInterface(new BpscJsBridge(), "QuizGramBpsc");
        webView.setWebChromeClient(new WebChromeClient());
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if (uri != null && VIRTUAL_HOST.equalsIgnoreCase(uri.getHost())) {
                    return serveLocalAsset(context, uri);
                }
                return super.shouldInterceptRequest(view, request);
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if (uri == null) return false;
                String url = uri.toString();
                if (url.toLowerCase(Locale.ROOT).endsWith(".pdf")) {
                    if (VIRTUAL_HOST.equalsIgnoreCase(uri.getHost()) || url.startsWith("file:///android_asset/bpsc_app/")) {
                        exportBundledPdfToDownloads(context, uri);
                        return true;
                    }
                }
                return false;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                try {
                    view.evaluateJavascript(SHARE_INJECT_JS, null);
                } catch (Throwable ignored) {
                }
            }
        });

        updateSectionTabStyles();
        webView.loadUrl(URL_BPSC);
        webContainer.addView(webView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        if (AndroidUtilities.isTablet()) {
            AndroidUtilities.runOnUIThread(() -> {
                if (getParentActivity() != null && webView != null && !isFullscreen) {
                    toggleFullscreen(context);
                }
            }, 140);
        }

        return fragmentView;
    }

    private TextView makeSectionTab(Context context, String label, Runnable onClick) {
        TextView tv = new TextView(context);
        tv.setText(label);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f);
        tv.setTypeface(AndroidUtilities.bold());
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setOnClickListener(v -> onClick.run());
        return tv;
    }

    private void updateSectionTabStyles() {
        int activeBg = Theme.getColor(Theme.key_featuredStickers_addButton);
        int idleBg = Theme.getColor(Theme.key_windowBackgroundGray);
        int idleFg = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText);
        if (tabBpsc != null) {
            boolean sel = activeSection == 0;
            tabBpsc.setTextColor(sel ? Color.WHITE : idleFg);
            tabBpsc.setBackground(Theme.createRoundRectDrawable(AndroidUtilities.dp(10), sel ? activeBg : idleBg));
        }
        if (tabSst != null) {
            boolean sel = activeSection == 1;
            tabSst.setTextColor(sel ? Color.WHITE : idleFg);
            tabSst.setBackground(Theme.createRoundRectDrawable(AndroidUtilities.dp(10), sel ? activeBg : idleBg));
        }
    }

    private void switchSection(int section) {
        if (webView == null) return;
        activeSection = section;
        updateSectionTabStyles();
        if (section == 0) {
            webView.loadUrl(URL_BPSC);
        } else {
            Toast.makeText(getParentActivity(), "Loading All Exam SST bank...", Toast.LENGTH_SHORT).show();
            webView.loadUrl(URL_SST);
        }
    }

    private WebResourceResponse serveLocalAsset(Context context, Uri uri) {
        try {
            String rawPath = uri.getPath();
            if (rawPath == null || rawPath.isEmpty() || "/".equals(rawPath)) {
                rawPath = "/index.html";
            }
            String relPath = rawPath.startsWith("/") ? rawPath.substring(1) : rawPath;
            relPath = URLDecoder.decode(relPath, StandardCharsets.UTF_8.name());
            if (relPath.contains("..")) {
                return new WebResourceResponse("text/plain", "UTF-8", 403, "Forbidden", null,
                        new ByteArrayInputStream("Forbidden".getBytes(StandardCharsets.UTF_8)));
            }
            Map<String, String> headers = new HashMap<>();
            headers.put("Access-Control-Allow-Origin", VIRTUAL_ORIGIN);
            headers.put("Cache-Control", "max-age=86400");

            // Open @ALL_EXAM_SST directly (AAPT2 strips .gz and stores all_exam_sst.html); fallback to .gz if needed
            if ("all_exam_sst.html".equalsIgnoreCase(relPath)) {
                try {
                    InputStream plain = context.getAssets().open(ASSET_PREFIX + "all_exam_sst.html");
                    return new WebResourceResponse("text/html", "UTF-8", 200, "OK", headers, plain);
                } catch (Throwable ignored) {
                    InputStream gzStream = new GZIPInputStream(context.getAssets().open(ASSET_PREFIX + "all_exam_sst.html.gz"), 65536);
                    return new WebResourceResponse("text/html", "UTF-8", 200, "OK", headers, gzStream);
                }
            }

            InputStream is = context.getAssets().open(ASSET_PREFIX + relPath);
            String mime = guessMimeType(relPath);
            String encoding = isTextMime(mime) ? "UTF-8" : null;
            return new WebResourceResponse(mime, encoding, 200, "OK", headers, is);
        } catch (Throwable t) {
            return new WebResourceResponse("text/plain", "UTF-8", 404, "Not Found", null,
                    new ByteArrayInputStream(("Not Found: " + uri.getPath()).getBytes(StandardCharsets.UTF_8)));
        }
    }

    private static String guessMimeType(String path) {
        String lower = path.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".html") || lower.endsWith(".htm")) return "text/html";
        if (lower.endsWith(".js") || lower.endsWith(".mjs")) return "application/javascript";
        if (lower.endsWith(".css")) return "text/css";
        if (lower.endsWith(".json") || lower.endsWith(".webmanifest")) return "application/json";
        if (lower.endsWith(".pdf")) return "application/pdf";
        if (lower.endsWith(".png")) return "image/png";
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        if (lower.endsWith(".webp")) return "image/webp";
        if (lower.endsWith(".svg")) return "image/svg+xml";
        if (lower.endsWith(".ico")) return "image/x-icon";
        if (lower.endsWith(".woff2")) return "font/woff2";
        if (lower.endsWith(".woff")) return "font/woff";
        if (lower.endsWith(".ttf")) return "font/ttf";
        if (lower.endsWith(".mp3")) return "audio/mpeg";
        return "application/octet-stream";
    }

    private static boolean isTextMime(String mime) {
        return mime.startsWith("text/")
                || "application/javascript".equals(mime)
                || "application/json".equals(mime)
                || "image/svg+xml".equals(mime);
    }

    private void triggerShareFromWebView() {
        if (webView == null) return;
        webView.evaluateJavascript(
                "(window.__qgExtractQuestion ? window.__qgExtractQuestion() : (document.body ? document.title : 'BPSC TRE 4.0'))",
                value -> openTelegramSharePicker(decodeJsString(value))
        );
    }

    private static String decodeJsString(String jsValue) {
        if (jsValue == null || "null".equals(jsValue) || "undefined".equals(jsValue)) return "";
        String s = jsValue;
        if (s.length() >= 2 && s.startsWith("\"") && s.endsWith("\"")) {
            s = s.substring(1, s.length() - 1);
        }
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char n = s.charAt(++i);
                if (n == 'n') sb.append('\n');
                else if (n == 'r') sb.append('\r');
                else if (n == 't') sb.append('\t');
                else if (n == '"') sb.append('"');
                else if (n == '\\') sb.append('\\');
                else if (n == 'u' && i + 4 < s.length()) {
                    try {
                        sb.append((char) Integer.parseInt(s.substring(i + 1, i + 5), 16));
                        i += 4;
                    } catch (Throwable ignored) {
                        sb.append("\\u");
                    }
                } else {
                    sb.append(n);
                }
            } else {
                sb.append(c);
            }
        }
        return sb.toString().trim();
    }

    private void openTelegramSharePicker(String rawText) {
        final String shareText = TextUtils.isEmpty(rawText)
                ? "BPSC TRE 4.0 तैयारी — QuizGram by Keshav Singh"
                : rawText;
        AndroidUtilities.runOnUIThread(() -> {
            if (getParentActivity() == null) return;
            if (isFullscreen) exitFullscreen();
            try {
                Bundle args = new Bundle();
                args.putBoolean("onlySelect", true);
                args.putInt("dialogsType", DialogsActivity.DIALOGS_TYPE_FORWARD);
                args.putBoolean("canSelectTopics", true);
                DialogsActivity picker = new DialogsActivity(args);
                picker.setDelegate((fragment, dids, message, param, notify, scheduleDate, scheduleRepeatPeriod, topicsFragment) -> {
                    if (dids != null && !dids.isEmpty()) {
                        for (MessagesStorage.TopicKey key : dids) {
                            SendMessagesHelper.getInstance(currentAccount)
                                    .sendMessage(SendMessagesHelper.SendMessageParams.of(shareText, key.dialogId));
                            if (!TextUtils.isEmpty(message)) {
                                SendMessagesHelper.getInstance(currentAccount)
                                        .sendMessage(SendMessagesHelper.SendMessageParams.of(message.toString(), key.dialogId));
                            }
                        }
                        Toast.makeText(getParentActivity(), "Telegram पर शेयर हो गया ✓", Toast.LENGTH_SHORT).show();
                    }
                    fragment.finishFragment();
                    return true;
                });
                presentFragment(picker);
            } catch (Throwable t) {
                Intent send = new Intent(Intent.ACTION_SEND);
                send.setType("text/plain");
                send.putExtra(Intent.EXTRA_TEXT, shareText);
                try {
                    getParentActivity().startActivity(Intent.createChooser(send, "Share question"));
                } catch (Throwable ignored) {
                }
            }
        });
    }

    private void toggleFullscreen(Context context) {
        if (isFullscreen) exitFullscreen();
        else enterFullscreen(context);
    }

    private void enterFullscreen(Context context) {
        if (isFullscreen || webView == null || getParentActivity() == null) return;
        try {
            if (webView.getParent() instanceof ViewGroup) {
                ((ViewGroup) webView.getParent()).removeView(webView);
            }

            Dialog dialog = new Dialog(getParentActivity(), android.R.style.Theme_Black_NoTitleBar_Fullscreen);
            Window window = dialog.getWindow();
            if (window != null) {
                window.setBackgroundDrawable(new ColorDrawable(Color.WHITE));
                window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
            }

            FrameLayout wrapper = new FrameLayout(context);
            wrapper.setBackgroundColor(Color.WHITE);
            wrapper.addView(webView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

            // Compact floating pill: switch section + Share + Back
            LinearLayout controls = new LinearLayout(context);
            controls.setOrientation(LinearLayout.HORIZONTAL);
            controls.setGravity(Gravity.CENTER_VERTICAL);
            controls.setPadding(AndroidUtilities.dp(8), AndroidUtilities.dp(4), AndroidUtilities.dp(6), AndroidUtilities.dp(4));
            controls.setBackground(Theme.createRoundRectDrawable(AndroidUtilities.dp(20), 0xD9102A51));

            TextView switchBtn = new TextView(context);
            switchBtn.setText(activeSection == 0 ? "SST Bank" : "BPSC 4.0");
            switchBtn.setTextColor(Color.WHITE);
            switchBtn.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11.5f);
            switchBtn.setTypeface(AndroidUtilities.bold());
            switchBtn.setPadding(AndroidUtilities.dp(8), AndroidUtilities.dp(5), AndroidUtilities.dp(8), AndroidUtilities.dp(5));
            switchBtn.setOnClickListener(v -> {
                switchSection(activeSection == 0 ? 1 : 0);
                switchBtn.setText(activeSection == 0 ? "SST Bank" : "BPSC 4.0");
            });
            controls.addView(switchBtn);

            ImageView shareBtn = new ImageView(context);
            shareBtn.setImageResource(R.drawable.msg_share);
            shareBtn.setColorFilter(Color.WHITE);
            shareBtn.setPadding(AndroidUtilities.dp(7), AndroidUtilities.dp(7), AndroidUtilities.dp(7), AndroidUtilities.dp(7));
            shareBtn.setOnClickListener(v -> triggerShareFromWebView());
            controls.addView(shareBtn, LayoutHelper.createLinear(34, 34));

            ImageView minBtn = new ImageView(context);
            minBtn.setImageResource(R.drawable.ic_ab_back);
            minBtn.setColorFilter(Color.WHITE);
            minBtn.setPadding(AndroidUtilities.dp(7), AndroidUtilities.dp(7), AndroidUtilities.dp(7), AndroidUtilities.dp(7));
            minBtn.setOnClickListener(v -> {
                if (webView != null && webView.canGoBack()) webView.goBack();
                else exitFullscreen();
            });
            controls.addView(minBtn, LayoutHelper.createLinear(34, 34));

            FrameLayout.LayoutParams lp = LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT,
                    Gravity.TOP | Gravity.END, 0, AndroidUtilities.dp(10), AndroidUtilities.dp(10), 0);
            wrapper.addView(controls, lp);

            dialog.setContentView(wrapper);
            dialog.setOnDismissListener(d -> restoreWebViewToFragment());
            dialog.setOnKeyListener((d, keyCode, event) -> {
                if (keyCode == android.view.KeyEvent.KEYCODE_BACK && event.getAction() == android.view.KeyEvent.ACTION_UP) {
                    if (webView != null && webView.canGoBack()) {
                        webView.goBack();
                        return true;
                    }
                    exitFullscreen();
                    return true;
                }
                return false;
            });

            fullscreenDialog = dialog;
            isFullscreen = true;
            dialog.show();
        } catch (Throwable t) {
            isFullscreen = false;
            restoreWebViewToFragment();
        }
    }

    private void exitFullscreen() {
        if (fullscreenDialog != null) {
            Dialog d = fullscreenDialog;
            fullscreenDialog = null;
            isFullscreen = false;
            try {
                d.dismiss();
            } catch (Throwable ignored) {
            }
        }
        restoreWebViewToFragment();
    }

    private void restoreWebViewToFragment() {
        isFullscreen = false;
        if (webView != null && webContainer != null && webView.getParent() != webContainer) {
            if (webView.getParent() instanceof ViewGroup) {
                ((ViewGroup) webView.getParent()).removeView(webView);
            }
            webContainer.addView(webView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        }
    }

    private class BpscJsBridge {
        @JavascriptInterface
        public void shareQuestion(String text) {
            openTelegramSharePicker(text);
        }
    }

    @Override
    public boolean onBackPressed(boolean invoked) {
        if (isFullscreen) {
            if (invoked) exitFullscreen();
            return false;
        }
        if (webView != null && webView.canGoBack()) {
            if (invoked) webView.goBack();
            return false;
        }
        return super.onBackPressed(invoked);
    }

    @Override
    public void onFragmentDestroy() {
        exitFullscreen();
        if (webView != null) {
            try {
                webView.stopLoading();
                webView.destroy();
            } catch (Throwable ignored) {
            }
            webView = null;
        }
        super.onFragmentDestroy();
    }

    private void exportBundledPdfToDownloads(Context context, Uri uri) {
        try {
            String path = uri.getPath();
            if (path == null) return;
            String assetPath;
            if (VIRTUAL_HOST.equalsIgnoreCase(uri.getHost())) {
                String rel = path.startsWith("/") ? path.substring(1) : path;
                assetPath = ASSET_PREFIX + URLDecoder.decode(rel, StandardCharsets.UTF_8.name());
            } else {
                assetPath = path.replace("/android_asset/", "");
                if (assetPath.startsWith("/")) assetPath = assetPath.substring(1);
            }
            String fileName = assetPath.substring(assetPath.lastIndexOf('/') + 1);
            InputStream is = context.getAssets().open(assetPath);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContentResolver resolver = context.getContentResolver();
                ContentValues values = new ContentValues();
                values.put(MediaStore.Downloads.DISPLAY_NAME, fileName);
                values.put(MediaStore.Downloads.MIME_TYPE, "application/pdf");
                values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                Uri outUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                if (outUri != null) {
                    OutputStream os = resolver.openOutputStream(outUri, "wt");
                    if (os != null) {
                        byte[] buf = new byte[8192];
                        int n;
                        while ((n = is.read(buf)) > 0) os.write(buf, 0, n);
                        os.flush();
                        os.close();
                    }
                    is.close();
                    Toast.makeText(context, "Saved to Downloads/" + fileName, Toast.LENGTH_LONG).show();
                    Intent viewIntent = new Intent(Intent.ACTION_VIEW);
                    viewIntent.setDataAndType(outUri, "application/pdf");
                    viewIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    try {
                        context.startActivity(viewIntent);
                    } catch (Throwable ignored) {
                    }
                    return;
                }
            }
            is.close();
            Toast.makeText(context, "PDF ready: " + fileName, Toast.LENGTH_SHORT).show();
        } catch (Throwable t) {
            Toast.makeText(context, "PDF error: " + t.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }
}
