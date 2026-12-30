package tw.nekomimi.nekogram.quizgram;

import android.annotation.SuppressLint;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.view.View;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;

import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

import java.io.InputStream;
import java.io.OutputStream;

/**
 * Integrated offline BPSC TRE 4.0 (TGT 9-10) study, mock test & notes app
 * running directly from bundled local assets (assets/bpsc_app/).
 */
public class QuizGramBpscActivity extends BaseFragment {

    private static final String START_URL = "file:///android_asset/bpsc_app/index.html";
    private WebView webView;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle("BPSC TRE 4.0 · TGT 9-10");
        actionBar.setSubtitle("Offline Notes & Mock Tests · Keshav Singh");
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    if (webView != null && webView.canGoBack()) {
                        webView.goBack();
                    } else {
                        finishFragment();
                    }
                }
            }
        });

        FrameLayout root = new FrameLayout(context);
        root.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
        fragmentView = root;

        webView = new WebView(context);
        webView.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setAllowFileAccess(true);
        settings.setAllowContentAccess(true);
        settings.setAllowFileAccessFromFileURLs(true);
        settings.setAllowUniversalAccessFromFileURLs(true);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);

        webView.setWebChromeClient(new WebChromeClient());
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if (uri == null) return false;
                String url = uri.toString();
                if (url.startsWith("file:///android_asset/bpsc_app/") && url.toLowerCase().endsWith(".pdf")) {
                    exportBundledPdfToDownloads(context, url);
                    return true;
                }
                if (url.startsWith("http://") || url.startsWith("https://")) {
                    // Keep Gemini / API calls working inside JS, open external links in browser if clicked
                    return false;
                }
                return false;
            }
        });

        webView.loadUrl(START_URL);
        root.addView(webView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        return fragmentView;
    }

    @Override
    public boolean onBackPressed(boolean invoked) {
        if (webView != null && webView.canGoBack()) {
            if (invoked) {
                webView.goBack();
            }
            return false;
        }
        return super.onBackPressed(invoked);
    }

    @Override
    public void onFragmentDestroy() {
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

    private void exportBundledPdfToDownloads(Context context, String fileUrl) {
        try {
            String assetPath = fileUrl.replace("file:///android_asset/", "");
            String fileName = assetPath.substring(assetPath.lastIndexOf('/') + 1);
            InputStream is = context.getAssets().open(assetPath);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContentResolver resolver = context.getContentResolver();
                ContentValues values = new ContentValues();
                values.put(MediaStore.Downloads.DISPLAY_NAME, fileName);
                values.put(MediaStore.Downloads.MIME_TYPE, "application/pdf");
                values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                Uri uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                if (uri != null) {
                    OutputStream os = resolver.openOutputStream(uri, "wt");
                    if (os != null) {
                        byte[] buf = new byte[8192];
                        int n;
                        while ((n = is.read(buf)) > 0) {
                            os.write(buf, 0, n);
                        }
                        os.flush();
                        os.close();
                    }
                    is.close();
                    Toast.makeText(context, "Saved to Downloads/" + fileName, Toast.LENGTH_LONG).show();
                    Intent viewIntent = new Intent(Intent.ACTION_VIEW);
                    viewIntent.setDataAndType(uri, "application/pdf");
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
