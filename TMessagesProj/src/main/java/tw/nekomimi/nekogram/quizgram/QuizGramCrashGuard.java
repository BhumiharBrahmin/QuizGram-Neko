package tw.nekomimi.nekogram.quizgram;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.MediaStore;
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
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Lightweight startup diagnostic helper for QuizGram-Neko.
 * Zero SharedPreferences access and zero runtime overhead after the first frame is drawn:
 * - Writes timestamped cold-start breadcrumbs to filesDir/quizgram_boot.log.
 * - Captures uncaught exceptions to quizgram_last_crash.txt.
 * - Runs a 20-second cold-start main-thread watchdog that dumps main + active thread stacks
 *   to quizgram_last_anr.txt if the UI thread stalls for 5+ seconds, exports QuizGram_Log.txt
 *   to public Downloads (MediaStore.Downloads on Android 10+), and opens QuizGramDiagActivity
 *   in the isolated :diag process so the exact reason is visible without PC/ADB or Android/data.
 */
public final class QuizGramCrashGuard {

    private static final String TAG = "QuizGramCrashGuard";
    private static final String DIAG_PROCESS_SUFFIX = ":diag";

    private static final String FILE_BOOT_LOG = "quizgram_boot.log";
    private static final String FILE_PREV_BOOT_LOG = "quizgram_prev_boot.log";
    private static final String FILE_BOOT_MARKER = "quizgram_boot_in_progress";
    private static final String FILE_OPEN_DIAG_FLAG = "quizgram_open_diag_flag";
    private static final String FILE_SKIP_DIAG_ONCE = "quizgram_skip_diag_once";
    private static final String FILE_LAST_CRASH = "quizgram_last_crash.txt";
    private static final String FILE_LAST_ANR = "quizgram_last_anr.txt";
    private static final String FILE_LAST_HANDLED = "quizgram_last_handled.txt";
    private static final String FILE_EXTERNAL_DIAG = "quizgram_diagnostics.txt";
    private static final String PUBLIC_DOWNLOAD_NAME = "QuizGram_Log.txt";

    private static final int MAX_REPORT_CHARS = 16000;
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

    private static volatile String cachedProcessName;
    private static volatile Context appContext;
    private static volatile File filesDir;
    private static volatile String lastStage = "none";
    private static volatile boolean redirectPendingOnLaunch = false;
    private static volatile Thread.UncaughtExceptionHandler previousHandler;

    private QuizGramCrashGuard() {
    }

    public static boolean isDiagProcess() {
        String name = cachedProcessName;
        if (name == null) {
            InputStream input = null;
            try {
                input = new FileInputStream("/proc/self/cmdline");
                byte[] buffer = new byte[256];
                int length = input.read(buffer);
                int end = 0;
                while (end < Math.max(0, length) && buffer[end] != 0) {
                    end++;
                }
                name = new String(buffer, 0, end, StandardCharsets.UTF_8);
            } catch (Throwable ignored) {
                name = "";
            } finally {
                if (input != null) {
                    try {
                        input.close();
                    } catch (Throwable ignored) {
                    }
                }
            }
            cachedProcessName = name;
        }
        return name.endsWith(DIAG_PROCESS_SUFFIX);
    }

    public static void install(Context context) {
        if (context == null || WidgetEngineService.isEngineProcess() || isDiagProcess()) {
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

            File skipFile = new File(filesDir, FILE_SKIP_DIAG_ONCE);
            boolean skipOnce = false;
            if (skipFile.exists()) {
                skipOnce = true;
                //noinspection ResultOfMethodCallIgnored
                skipFile.delete();
            }

            boolean previousFailed = rotatePreviousBootAndCheckFailure(filesDir);
            if (previousFailed && !skipOnce) {
                redirectPendingOnLaunch = true;
                // Do not overwrite previous boot logs or start watchdog if we're redirecting to :diag.
                return;
            }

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

    public static boolean shouldRedirectToDiag() {
        return redirectPendingOnLaunch;
    }

    public static boolean openDiagActivityNow(Activity activity) {
        if (activity == null) {
            return false;
        }
        redirectPendingOnLaunch = false;
        try {
            Intent intent = new Intent(activity, QuizGramDiagActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            activity.startActivity(intent);
            return true;
        } catch (Throwable t) {
            Log.e(TAG, "Failed to open QuizGramDiagActivity", t);
            return false;
        }
    }

    public static void setAppContext(Context context) {
        if (context == null || WidgetEngineService.isEngineProcess() || isDiagProcess()) {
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
        if (!installed.get() || redirectPendingOnLaunch || stage == null) {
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
                writeTextFile(new File(dir, FILE_BOOT_LOG), deviceHeader(appContext) + "\n--- Boot Stages ---\n" + full);
            }
        } catch (Throwable ignored) {
        }
    }

    public static void recordHandled(String where, Throwable throwable) {
        if (!installed.get() || throwable == null) {
            return;
        }
        try {
            String report = deviceHeader(appContext)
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
        if (!installed.get() || redirectPendingOnLaunch) {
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
                    deleteIfExists(new File(dir, FILE_BOOT_MARKER));
                    deleteIfExists(new File(dir, FILE_OPEN_DIAG_FLAG));
                }
            } catch (Throwable ignored) {
            }
        }
    }

    public static void showPendingReportIfAny(Activity activity) {
        if (!installed.get() || redirectPendingOnLaunch || activity == null) {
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
                    String report = collectPendingReport(activity.getFilesDir(), false);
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

    public static String readFullReportForUi(Context context) {
        if (context == null) {
            return "No context.";
        }
        File dir = context.getFilesDir();
        String report = collectPendingReport(dir, true);
        if (report == null || report.isEmpty()) {
            return deviceHeader(context) + "\n\nNo crash/freeze report recorded yet.";
        }
        return report;
    }

    public static void clearReports(Context context) {
        File dir = context != null ? context.getFilesDir() : filesDir;
        if (dir == null) {
            return;
        }
        String[] names = {
                FILE_LAST_CRASH,
                FILE_LAST_ANR,
                FILE_LAST_HANDLED,
                FILE_PREV_BOOT_LOG,
                FILE_BOOT_MARKER,
                FILE_OPEN_DIAG_FLAG
        };
        for (String name : names) {
            deleteIfExists(new File(dir, name));
        }
    }

    public static void setSkipDiagOnce(Context context) {
        if (context == null) {
            return;
        }
        writeTextFile(new File(context.getFilesDir(), FILE_SKIP_DIAG_ONCE), "1\n");
    }

    public static String saveToPublicDownloads(Context context, String content) {
        if (context == null || content == null || content.isEmpty()) {
            return "Nothing to save.";
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                ContentResolver resolver = context.getContentResolver();
                Uri existing = findExistingDownload(resolver, PUBLIC_DOWNLOAD_NAME);
                Uri target = existing;
                if (target == null) {
                    ContentValues values = new ContentValues();
                    values.put(MediaStore.Downloads.DISPLAY_NAME, PUBLIC_DOWNLOAD_NAME);
                    values.put(MediaStore.Downloads.MIME_TYPE, "text/plain");
                    values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                    target = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                }
                if (target != null) {
                    OutputStream os = null;
                    try {
                        os = resolver.openOutputStream(target, "wt");
                        if (os != null) {
                            os.write(content.getBytes(StandardCharsets.UTF_8));
                            os.flush();
                            return "Saved to Downloads/" + PUBLIC_DOWNLOAD_NAME;
                        }
                    } finally {
                        if (os != null) {
                            try {
                                os.close();
                            } catch (Throwable ignored) {
                            }
                        }
                    }
                }
            } catch (Throwable t) {
                Log.e(TAG, "MediaStore download save failed", t);
            }
        }
        try {
            File ext = context.getExternalFilesDir(null);
            if (ext != null) {
                File out = new File(ext, FILE_EXTERNAL_DIAG);
                writeTextFile(out, content);
                return "Saved to " + out.getAbsolutePath();
            }
        } catch (Throwable ignored) {
        }
        return "Save failed; please use Copy button.";
    }

    private static Uri findExistingDownload(ContentResolver resolver, String displayName) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return null;
        }
        Cursor cursor = null;
        try {
            cursor = resolver.query(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    new String[]{MediaStore.Downloads._ID},
                    MediaStore.Downloads.DISPLAY_NAME + "=?",
                    new String[]{displayName},
                    null
            );
            if (cursor != null && cursor.moveToFirst()) {
                long id = cursor.getLong(0);
                return Uri.withAppendedPath(MediaStore.Downloads.EXTERNAL_CONTENT_URI, String.valueOf(id));
            }
        } catch (Throwable ignored) {
        } finally {
            if (cursor != null) {
                try {
                    cursor.close();
                } catch (Throwable ignored) {
                }
            }
        }
        return null;
    }

    private static boolean rotatePreviousBootAndCheckFailure(File dir) {
        File marker = new File(dir, FILE_BOOT_MARKER);
        File openDiag = new File(dir, FILE_OPEN_DIAG_FLAG);
        File lastCrash = new File(dir, FILE_LAST_CRASH);
        File lastAnr = new File(dir, FILE_LAST_ANR);
        File bootLog = new File(dir, FILE_BOOT_LOG);
        File prevBootLog = new File(dir, FILE_PREV_BOOT_LOG);

        boolean incompletePrev = marker.exists();
        if (incompletePrev && bootLog.exists() && bootLog.length() > 0) {
            String prev = readTextFile(bootLog);
            if (!prev.isEmpty()) {
                writeTextFile(prevBootLog, prev);
            }
        }
        return openDiag.exists() || lastCrash.exists() || lastAnr.exists() || incompletePrev;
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
                + deviceHeader(appContext)
                + "\nThread: " + (thread != null ? thread.getName() : "unknown")
                + "\nLast Stage: " + lastStage + "\n\n"
                + stackTraceOf(throwable)
                + "\n--- Boot Stages ---\n" + getBootStages();
        File dir = filesDir;
        if (dir != null) {
            writeTextFile(new File(dir, FILE_LAST_CRASH), report);
            writeTextFile(new File(dir, FILE_OPEN_DIAG_FLAG), "crash\n");
        }
        mirrorExternal(report);
        Context ctx = appContext;
        if (ctx != null) {
            saveToPublicDownloads(ctx, report);
        }
    }

    private static void recordAnr(long stalledMs) {
        StringBuilder sb = new StringBuilder(4096);
        sb.append("=== QuizGram Freeze/ANR Report ===\n");
        sb.append(deviceHeader(appContext)).append('\n');
        sb.append("Main thread stalled for: ").append(stalledMs).append(" ms\n");
        sb.append("Last Stage: ").append(lastStage).append("\n\n");
        sb.append("--- Main Thread Stack ---\n");
        Thread mainThread = null;
        try {
            mainThread = Looper.getMainLooper().getThread();
            for (StackTraceElement el : mainThread.getStackTrace()) {
                sb.append("    at ").append(el.toString()).append('\n');
            }
        } catch (Throwable t) {
            sb.append("Unable to read main thread stack: ").append(t).append('\n');
        }
        sb.append("\n--- Boot Stages ---\n").append(getBootStages());
        sb.append("\n--- Other Active Threads ---\n");
        try {
            int count = 0;
            Map<Thread, StackTraceElement[]> all = Thread.getAllStackTraces();
            for (Map.Entry<Thread, StackTraceElement[]> entry : all.entrySet()) {
                Thread t = entry.getKey();
                if (t == mainThread || t == Thread.currentThread()) {
                    continue;
                }
                StackTraceElement[] trace = entry.getValue();
                if (trace == null || trace.length == 0) {
                    continue;
                }
                if (count >= 12 || sb.length() > MAX_REPORT_CHARS - 1000) {
                    break;
                }
                sb.append("[").append(t.getName()).append("] ").append(t.getState()).append('\n');
                int limit = Math.min(trace.length, 10);
                for (int i = 0; i < limit; i++) {
                    sb.append("    at ").append(trace[i].toString()).append('\n');
                }
                count++;
            }
        } catch (Throwable ignored) {
        }
        String report = sb.toString();
        File dir = filesDir;
        if (dir != null) {
            writeTextFile(new File(dir, FILE_LAST_ANR), report);
            writeTextFile(new File(dir, FILE_OPEN_DIAG_FLAG), "anr\n");
        }
        mirrorExternal(report);
        Context ctx = appContext;
        if (ctx != null) {
            saveToPublicDownloads(ctx, report);
            try {
                Intent intent = new Intent(ctx, QuizGramDiagActivity.class);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                ctx.startActivity(intent);
            } catch (Throwable t) {
                Log.e(TAG, "Background launch of QuizGramDiagActivity blocked", t);
            }
        }
    }

    private static String collectPendingReport(File dir, boolean includeBootLog) {
        if (dir == null) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        appendIfExists(sb, new File(dir, FILE_LAST_CRASH));
        appendIfExists(sb, new File(dir, FILE_LAST_ANR));
        appendIfExists(sb, new File(dir, FILE_LAST_HANDLED));
        File prev = new File(dir, FILE_PREV_BOOT_LOG);
        if (prev.exists() && prev.length() > 0) {
            if (sb.length() > 0) {
                sb.append("\n\n");
            }
            sb.append("=== Previous Launch Interrupted / Froze ===\n");
            sb.append(readTextFile(prev));
        }
        if (includeBootLog) {
            File cur = new File(dir, FILE_BOOT_LOG);
            if (cur.exists() && cur.length() > 0) {
                if (sb.length() > 0) {
                    sb.append("\n\n");
                }
                sb.append("=== Latest Boot Log ===\n");
                sb.append(readTextFile(cur));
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
                    clearReports(activity);
                })
                .setNegativeButton("Dismiss", (dialog, which) -> clearReports(activity))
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

    private static String deviceHeader(Context ctx) {
        String pkg = ctx != null ? ctx.getPackageName() : "app.quizgram.neko";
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

    private static void deleteIfExists(File file) {
        try {
            if (file.exists()) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            }
        } catch (Throwable ignored) {
        }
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
