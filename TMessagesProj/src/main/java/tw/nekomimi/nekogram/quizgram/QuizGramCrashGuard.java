package tw.nekomimi.nekogram.quizgram;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.telegram.utils.twidget.WidgetEngineService;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Lightweight startup diagnostic helper for QuizGram-Neko.
 * Zero SharedPreferences access and zero runtime overhead after the first frame is drawn:
 * - Writes timestamped cold-start breadcrumbs to filesDir/quizgram_boot.log.
 * - Captures uncaught exceptions to quizgram_last_crash.txt.
 * - Runs a 20-second cold-start main-thread watchdog that dumps the main thread stack
 *   to quizgram_last_anr.txt if the UI thread stalls for 5+ seconds, then exits.
 * - Mirrors reports to getExternalFilesDir(null)/quizgram_diagnostics.txt so they can
 *   be read from a file manager without ADB/PC if the UI cannot open.
 * - Shows a copyable system AlertDialog on the next launch when a crash/ANR/incomplete boot exists.
 */
public final class QuizGramCrashGuard {

    private static final String TAG = "QuizGramCrashGuard";
    private static final String FILE_BOOT_LOG = "quizgram_boot.log";
    private static final String FILE_PREV_BOOT_LOG = "quizgram_prev_boot.log";
    private static final String FILE_BOOT_MARKER = "quizgram_boot_in_progress";
    private static final String FILE_LAST_CRASH = "quizgram_last_crash.txt";
    private static final String FILE_LAST_ANR = "quizgram_last_anr.txt";
    private static final String FILE_LAST_HANDLED = "quizgram_last_handled.txt";
    private static final String FILE_EXTERNAL_DIAG = "quizgram_diagnostics.txt";

    private static final int MAX_REPORT_CHARS = 12000;
    private static final long WATCHDOG_TICK_MS = 1000L;
    private static final long WATCHDOG_STALL_MS = 5000L;
    private static final long WATCHDOG_MAX_DURATION_MS = 20000L;

    private static final AtomicBoolean installed = new AtomicBoolean(false);
    private static final AtomicBoolean ready = new AtomicBoolean(false);
    private static final AtomicBoolean anrCapturedThisBoot = new AtomicBoolean(false);
    private static final AtomicBoolean dialogCheckedThisBoot = new AtomicBoolean(false);
    private static final AtomicLong bootStartElapsedMs = new AtomicLong(0L);
    private static final AtomicLong lastHeartbeatElapsedMs = new AtomicLong(0L);
    private static final StringBuilder bootBuffer = new StringBuilder(1024);

    private static volatile Context appContext;
    private static volatile File filesDir;
    private static volatile String lastStage = "none";
    private static volatile Thread.UncaughtExceptionHandler previousHandler;

    private QuizGramCrashGuard() {
    }

    public static void install(Context context) {
        if (context == null || WidgetEngineService.isEngineProcess()) {
            return;
        }
        if (!installed.compareAndSet(false, true)) {
            return;
        }
        try {
            appContext = context.getApplicationContext() != null ? context.getApplicationContext() : context;
            filesDir = context.getFilesDir();
            bootStartElapsedMs.set(SystemClock.elapsedRealtime());
            lastHeartbeatElapsedMs.set(bootStartElapsedMs.get());

            rotatePreviousBootLog();
            writeTextFile(new File(filesDir, FILE_BOOT_MARKER), timestampNow() + "\n");
            synchronized (bootBuffer) {
                bootBuffer.setLength(0);
            }
            mark("attachBaseContext");

            previousHandler = Thread.getDefaultUncaughtExceptionHandler();
            Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
                try {
                    recordCrash(thread, throwable);
                } catch (Throwable ignored) {
                }
                Thread.UncaughtExceptionHandler prev = previousHandler;
                if (prev != null) {
                    prev.uncaughtException(thread, throwable);
                }
            });

            startBootWatchdog();
        } catch (Throwable t) {
            Log.e(TAG, "Failed to install crash guard", t);
        }
    }

    public static void setAppContext(Context context) {
        if (context == null || WidgetEngineService.isEngineProcess()) {
            return;
        }
        appContext = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        if (filesDir == null) {
            try {
                filesDir = appContext.getFilesDir();
            } catch (Throwable ignored) {
            }
        }
    }

    public static void mark(String stage) {
        if (!installed.get() || stage == null) {
            return;
        }
        lastStage = stage;
        long deltaMs = Math.max(0L, SystemClock.elapsedRealtime() - bootStartElapsedMs.get());
        String line = "+" + deltaMs + "ms " + stage + "\n";
        String full;
        synchronized (bootBuffer) {
            if (bootBuffer.length() < 8000) {
                bootBuffer.append(line);
            }
            full = bootBuffer.toString();
        }
        try {
            File dir = filesDir;
            if (dir != null) {
                writeTextFile(new File(dir, FILE_BOOT_LOG), deviceHeader() + "\n--- Boot Stages ---\n" + full);
            }
        } catch (Throwable ignored) {
        }
    }

    public static void recordHandled(String where, Throwable throwable) {
        if (!installed.get() || throwable == null) {
            return;
        }
        try {
            String report = deviceHeader()
                    + "\n--- Handled Error at " + where + " (lastStage=" + lastStage + ") ---\n"
                    + stackTraceOf(throwable)
                    + "\n--- Boot Stages ---\n" + getBootStages();
            File dir = filesDir;
            if (dir != null) {
                writeTextFile(new File(dir, FILE_LAST_HANDLED), report);
            }
            mirrorExternal(report);
            Log.e(TAG, "Handled error at " + where, throwable);
        } catch (Throwable ignored) {
        }
    }

    public static void markReady(Context context) {
        if (!installed.get()) {
            return;
        }
        if (context != null) {
            setAppContext(context);
        }
        if (ready.compareAndSet(false, true)) {
            mark("firstFrameDrawn");
            try {
                File dir = filesDir;
                if (dir != null) {
                    File marker = new File(dir, FILE_BOOT_MARKER);
                    if (marker.exists()) {
                        //noinspection ResultOfMethodCallIgnored
                        marker.delete();
                    }
                }
            } catch (Throwable ignored) {
            }
        }
    }

    public static void showPendingReportIfAny(Activity activity) {
        if (!installed.get() || activity == null) {
            return;
        }
        if (!dialogCheckedThisBoot.compareAndSet(false, true)) {
            return;
        }
        try {
            View decor = activity.getWindow() != null ? activity.getWindow().getDecorView() : null;
            if (decor == null) {
                return;
            }
            decor.postDelayed(() -> {
                try {
                    if (activity.isFinishing() || activity.isDestroyed()) {
                        return;
                    }
                    String report = collectPendingReport();
                    if (report == null || report.isEmpty()) {
                        return;
                    }
                    showReportDialog(activity, report);
                } catch (Throwable t) {
                    Log.e(TAG, "Failed to show diagnostic report", t);
                }
            }, 800L);
        } catch (Throwable t) {
            Log.e(TAG, "Failed to schedule diagnostic report", t);
        }
    }

    private static void rotatePreviousBootLog() {
        File dir = filesDir;
        if (dir == null) {
            return;
        }
        File marker = new File(dir, FILE_BOOT_MARKER);
        File bootLog = new File(dir, FILE_BOOT_LOG);
        File prevBootLog = new File(dir, FILE_PREV_BOOT_LOG);
        if (marker.exists() && bootLog.exists() && bootLog.length() > 0) {
            String prev = readTextFile(bootLog);
            if (!prev.isEmpty()) {
                writeTextFile(prevBootLog, prev);
                mirrorExternal("=== Previous Launch Did Not Finish ===\n" + prev);
            }
        }
    }

    private static void startBootWatchdog() {
        Thread watchdog = new Thread(() -> {
            Handler mainHandler = new Handler(Looper.getMainLooper());
            Runnable heartbeat = () -> lastHeartbeatElapsedMs.set(SystemClock.elapsedRealtime());
            long start = bootStartElapsedMs.get();
            while (!ready.get()) {
                long now = SystemClock.elapsedRealtime();
                if (now - start > WATCHDOG_MAX_DURATION_MS) {
                    break;
                }
                mainHandler.post(heartbeat);
                try {
                    Thread.sleep(WATCHDOG_TICK_MS);
                } catch (InterruptedException ignored) {
                    break;
                }
                if (ready.get()) {
                    break;
                }
                long stalledMs = SystemClock.elapsedRealtime() - lastHeartbeatElapsedMs.get();
                if (stalledMs >= WATCHDOG_STALL_MS && anrCapturedThisBoot.compareAndSet(false, true)) {
                    recordAnr(stalledMs);
                }
            }
        }, "QuizGram-BootWatchdog");
        watchdog.setDaemon(true);
        watchdog.start();
    }

    private static void recordCrash(Thread thread, Throwable throwable) {
        String report = "=== QuizGram Crash Report ===\n"
                + deviceHeader()
                + "\nThread: " + (thread != null ? thread.getName() : "unknown")
                + "\nLast Stage: " + lastStage + "\n\n"
                + stackTraceOf(throwable)
                + "\n--- Boot Stages ---\n" + getBootStages();
        File dir = filesDir;
        if (dir != null) {
            writeTextFile(new File(dir, FILE_LAST_CRASH), report);
        }
        mirrorExternal(report);
    }

    private static void recordAnr(long stalledMs) {
        StringBuilder sb = new StringBuilder(2048);
        sb.append("=== QuizGram Freeze/ANR Report ===\n");
        sb.append(deviceHeader()).append('\n');
        sb.append("Main thread stalled for: ").append(stalledMs).append(" ms\n");
        sb.append("Last Stage: ").append(lastStage).append("\n\n");
        sb.append("--- Main Thread Stack ---\n");
        try {
            Thread mainThread = Looper.getMainLooper().getThread();
            for (StackTraceElement el : mainThread.getStackTrace()) {
                sb.append("    at ").append(el.toString()).append('\n');
            }
        } catch (Throwable t) {
            sb.append("Unable to read main thread stack: ").append(t).append('\n');
        }
        sb.append("\n--- Boot Stages ---\n").append(getBootStages());
        String report = sb.toString();
        File dir = filesDir;
        if (dir != null) {
            writeTextFile(new File(dir, FILE_LAST_ANR), report);
        }
        mirrorExternal(report);
    }

    private static String collectPendingReport() {
        File dir = filesDir;
        if (dir == null) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        appendIfExists(sb, new File(dir, FILE_LAST_CRASH));
        appendIfExists(sb, new File(dir, FILE_LAST_ANR));
        appendIfExists(sb, new File(dir, FILE_LAST_HANDLED));
        if (sb.length() == 0) {
            File prev = new File(dir, FILE_PREV_BOOT_LOG);
            if (prev.exists() && prev.length() > 0) {
                sb.append("=== Previous Launch Interrupted / Froze ===\n");
                sb.append(readTextFile(prev));
            }
        }
        if (sb.length() == 0) {
            return null;
        }
        if (sb.length() > MAX_REPORT_CHARS) {
            return sb.substring(0, MAX_REPORT_CHARS) + "\n...(truncated)";
        }
        return sb.toString();
    }

    private static void appendIfExists(StringBuilder sb, File file) {
        if (file.exists() && file.length() > 0) {
            if (sb.length() > 0) {
                sb.append("\n\n");
            }
            sb.append(readTextFile(file));
        }
    }

    private static void clearReports() {
        File dir = filesDir;
        if (dir == null) {
            return;
        }
        String[] names = {FILE_LAST_CRASH, FILE_LAST_ANR, FILE_LAST_HANDLED, FILE_PREV_BOOT_LOG};
        for (String name : names) {
            try {
                File f = new File(dir, name);
                if (f.exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    f.delete();
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private static void showReportDialog(Activity activity, String report) {
        ScrollView scroll = new ScrollView(activity);
        TextView tv = new TextView(activity);
        int pad = (int) (16 * activity.getResources().getDisplayMetrics().density);
        tv.setPadding(pad, pad, pad, pad);
        tv.setText(report);
        tv.setTextSize(11f);
        tv.setTypeface(Typeface.MONOSPACE);
        tv.setTextIsSelectable(true);
        scroll.addView(tv);

        new AlertDialog.Builder(activity)
                .setTitle("QuizGram Diagnostic Report")
                .setView(scroll)
                .setCancelable(true)
                .setPositiveButton("Copy", (dialog, which) -> {
                    try {
                        ClipboardManager cm = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
                        if (cm != null) {
                            cm.setPrimaryClip(ClipData.newPlainText("QuizGram Diagnostics", report));
                            Toast.makeText(activity, "Diagnostic report copied", Toast.LENGTH_SHORT).show();
                        }
                    } catch (Throwable ignored) {
                    }
                    clearReports();
                })
                .setNegativeButton("Dismiss", (dialog, which) -> clearReports())
                .show();
    }

    private static void mirrorExternal(String text) {
        try {
            Context ctx = appContext;
            if (ctx == null) {
                return;
            }
            File ext = ctx.getExternalFilesDir(null);
            if (ext != null) {
                writeTextFile(new File(ext, FILE_EXTERNAL_DIAG), text);
            }
        } catch (Throwable ignored) {
        }
    }

    private static String deviceHeader() {
        String pkg = appContext != null ? appContext.getPackageName() : "app.quizgram.neko";
        String abi = (Build.SUPPORTED_ABIS != null && Build.SUPPORTED_ABIS.length > 0) ? Build.SUPPORTED_ABIS[0] : "unknown";
        return "Time: " + timestampNow()
                + "\nPackage: " + pkg
                + "\nDevice: " + Build.MANUFACTURER + " " + Build.MODEL
                + "\nAndroid: " + Build.VERSION.RELEASE + " (SDK " + Build.VERSION.SDK_INT + ")"
                + "\nABI: " + abi;
    }

    private static String getBootStages() {
        synchronized (bootBuffer) {
            return bootBuffer.toString();
        }
    }

    private static String timestampNow() {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date());
    }

    private static String stackTraceOf(Throwable throwable) {
        StringWriter sw = new StringWriter();
        PrintWriter pw = new PrintWriter(sw);
        throwable.printStackTrace(pw);
        pw.flush();
        return sw.toString();
    }

    private static void writeTextFile(File file, String content) {
        FileOutputStream fos = null;
        try {
            File parent = file.getParentFile();
            if (parent != null && !parent.exists()) {
                //noinspection ResultOfMethodCallIgnored
                parent.mkdirs();
            }
            fos = new FileOutputStream(file, false);
            fos.write(content.getBytes(StandardCharsets.UTF_8));
            fos.flush();
        } catch (Throwable ignored) {
        } finally {
            if (fos != null) {
                try {
                    fos.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private static String readTextFile(File file) {
        BufferedReader br = null;
        try {
            br = new BufferedReader(new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null && sb.length() < MAX_REPORT_CHARS) {
                sb.append(line).append('\n');
            }
            return sb.toString();
        } catch (Throwable ignored) {
            return "";
        } finally {
            if (br != null) {
                try {
                    br.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }
}
