package tw.nekomimi.nekogram.quizgram;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.telegram.ui.LaunchActivity;

/**
 * Zero-dependency diagnostic viewer running in the isolated :diag process so it renders
 * immediately even if Telegram's main process crashes or freezes on the splash screen.
 */
public final class QuizGramDiagActivity extends Activity {

    private TextView reportView;
    private String reportText = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setTheme(android.R.style.Theme_DeviceDefault_NoActionBar);
        super.onCreate(savedInstanceState);

        reportText = QuizGramCrashGuard.readFullReportForUi(this);

        float d = getResources().getDisplayMetrics().density;
        int pad = (int) (14 * d);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#12161E"));
        root.setPadding(pad, (int) (36 * d), pad, (int) (20 * d));

        TextView title = new TextView(this);
        title.setText("QuizGram Diagnostic Report");
        title.setTextColor(Color.parseColor("#FFFFFF"));
        title.setTextSize(18f);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("Copy this log or tap Save to write Downloads/QuizGram_Log.txt.");
        subtitle.setTextColor(Color.parseColor("#9FB0C7"));
        subtitle.setTextSize(12f);
        subtitle.setPadding(0, (int) (4 * d), 0, (int) (10 * d));
        root.addView(subtitle);

        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.setGravity(Gravity.CENTER_VERTICAL);

        Button copyBtn = makeButton("Copy Log", "#2F81F7");
        copyBtn.setOnClickListener(v -> copyReport());
        row1.addView(copyBtn, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Button saveBtn = makeButton("Save Downloads", "#238636");
        LinearLayout.LayoutParams saveLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        saveLp.leftMargin = (int) (8 * d);
        saveBtn.setOnClickListener(v -> {
            String msg = QuizGramCrashGuard.saveToPublicDownloads(this, reportText);
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
        });
        row1.addView(saveBtn, saveLp);
        root.addView(row1);

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams row2Lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        row2Lp.topMargin = (int) (8 * d);
        row2Lp.bottomMargin = (int) (10 * d);

        Button retryBtn = makeButton("Try Open QuizGram", "#6E7681");
        retryBtn.setOnClickListener(v -> {
            QuizGramCrashGuard.clearReports(this);
            QuizGramCrashGuard.setSkipDiagOnce(this);
            try {
                Intent intent = new Intent(this, LaunchActivity.class);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                startActivity(intent);
            } catch (Throwable t) {
                Toast.makeText(this, "Open failed: " + t, Toast.LENGTH_LONG).show();
            }
            finish();
        });
        row2.addView(retryBtn, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Button clearBtn = makeButton("Clear Log", "#8957E5");
        LinearLayout.LayoutParams clearLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        clearLp.leftMargin = (int) (8 * d);
        clearBtn.setOnClickListener(v -> {
            QuizGramCrashGuard.clearReports(this);
            reportText = QuizGramCrashGuard.readFullReportForUi(this);
            reportView.setText(reportText);
            Toast.makeText(this, "Cleared", Toast.LENGTH_SHORT).show();
        });
        row2.addView(clearBtn, clearLp);
        root.addView(row2, row2Lp);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.parseColor("#0D1117"));
        reportView = new TextView(this);
        reportView.setText(reportText);
        reportView.setTextColor(Color.parseColor("#E6EDF3"));
        reportView.setTextSize(11f);
        reportView.setTypeface(Typeface.MONOSPACE);
        reportView.setTextIsSelectable(true);
        reportView.setPadding((int) (10 * d), (int) (10 * d), (int) (10 * d), (int) (10 * d));
        scroll.addView(reportView);

        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        root.addView(scroll, scrollLp);

        setContentView(root);
    }

    private Button makeButton(String label, String hexColor) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setBackgroundColor(Color.parseColor(hexColor));
        return b;
    }

    private void copyReport() {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("QuizGram Diagnostics", reportText));
                Toast.makeText(this, "Diagnostic report copied", Toast.LENGTH_SHORT).show();
            }
        } catch (Throwable t) {
            Toast.makeText(this, "Copy failed: " + t, Toast.LENGTH_SHORT).show();
        }
    }
}
