package tw.nekomimi.nekogram.quizgram;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.telegram.messenger.FileLoader;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Enforces a hard local cache limit (e.g. 100 / 200 / 300 / 400 / 500 MB) by
 * periodically deleting the oldest cached media files so QuizGram stays fast
 * and never grows past the user's configured storage cap.
 */
public final class QuizGramCacheManager {

    private static final String TAG = "QuizGramCacheManager";
    private static final long BYTES_PER_MB = 1024L * 1024L;
    private static final long TRIM_TARGET_PERCENT = 85L;
    private static final long CHECK_INTERVAL_SECONDS = 1800L;

    private static final AtomicBoolean started = new AtomicBoolean(false);
    private static final AtomicBoolean cleaning = new AtomicBoolean(false);
    private static final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "QuizGram-CacheGuard");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });
    private static final Handler mainHandler = new Handler(Looper.getMainLooper());

    private static volatile long lastMeasuredBytes = -1L;

    private QuizGramCacheManager() {
    }

    public static void startPeriodicEnforcement(Context context) {
        if (context == null || QuizGramCrashGuard.isDiagProcess()) {
            return;
        }
        final Context appCtx = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        if (!started.compareAndSet(false, true)) {
            return;
        }
        executor.scheduleWithFixedDelay(() -> {
            try {
                enforceLimit(appCtx, false);
            } catch (Throwable t) {
                Log.w(TAG, "Cache enforcement failed", t);
            }
        }, 120L, CHECK_INTERVAL_SECONDS, TimeUnit.SECONDS);
    }

    public static void cleanNowAsync(Context context, Runnable onDone) {
        if (context == null) {
            return;
        }
        final Context appCtx = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        executor.execute(() -> {
            try {
                enforceLimit(appCtx, true);
            } catch (Throwable t) {
                Log.w(TAG, "Manual cache clean failed", t);
            } finally {
                if (onDone != null) {
                    mainHandler.post(onDone);
                }
            }
        });
    }

    public static void enforceLimitAsync(Context context) {
        if (context == null) {
            return;
        }
        final Context appCtx = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        executor.execute(() -> {
            try {
                enforceLimit(appCtx, false);
            } catch (Throwable t) {
                Log.w(TAG, "Async cache enforce failed", t);
            }
        });
    }

    public static String getCacheStatusLabel(Context context) {
        int limitMb = QuizGramConfig.getCacheLimitMb(context);
        long bytes = lastMeasuredBytes;
        String usage = bytes >= 0 ? formatBytes(bytes) : "Scanning...";
        if (limitMb <= 0) {
            return usage + " · No limit";
        }
        return usage + " / " + limitMb + " MB max (auto-clean)";
    }

    public static long enforceLimit(Context context, boolean forceDeleteAllAboveZero) {
        if (context == null || !cleaning.compareAndSet(false, true)) {
            return lastMeasuredBytes;
        }
        if (!forceDeleteAllAboveZero && QuizGramFocusVisuals.isQuizBoost(context) && lastMeasuredBytes >= 0L) {
            int cap = QuizGramConfig.getCacheLimitMb(context);
            if (cap <= 0 || lastMeasuredBytes < (cap + 25L) * BYTES_PER_MB) {
                cleaning.set(false);
                return lastMeasuredBytes;
            }
        }
        try {
            ArrayList<File> files = collectCacheFiles(context);
            long totalBytes = 0L;
            for (File f : files) {
                totalBytes += f.length();
            }

            int limitMb = QuizGramConfig.getCacheLimitMb(context);
            long limitBytes = limitMb > 0 ? limitMb * BYTES_PER_MB : 0L;
            long targetBytes = forceDeleteAllAboveZero
                    ? 0L
                    : (limitBytes > 0 ? (limitBytes * TRIM_TARGET_PERCENT) / 100L : Long.MAX_VALUE);

            if ((forceDeleteAllAboveZero && totalBytes > 0L) || (limitBytes > 0L && totalBytes > limitBytes)) {
                Collections.sort(files, Comparator.comparingLong(File::lastModified));
                for (File f : files) {
                    if (totalBytes <= targetBytes) {
                        break;
                    }
                    long size = f.length();
                    if (f.delete()) {
                        totalBytes = Math.max(0L, totalBytes - size);
                    }
                }
            }

            lastMeasuredBytes = totalBytes;
            return totalBytes;
        } finally {
            cleaning.set(false);
        }
    }

    private static ArrayList<File> collectCacheFiles(Context context) {
        ArrayList<File> out = new ArrayList<>();
        Set<String> seenDirs = new HashSet<>();

        int[] mediaDirs = {
                FileLoader.MEDIA_DIR_IMAGE,
                FileLoader.MEDIA_DIR_IMAGE_PUBLIC,
                FileLoader.MEDIA_DIR_VIDEO,
                FileLoader.MEDIA_DIR_VIDEO_PUBLIC,
                FileLoader.MEDIA_DIR_AUDIO,
                FileLoader.MEDIA_DIR_DOCUMENT,
                FileLoader.MEDIA_DIR_STORIES,
                FileLoader.MEDIA_DIR_CACHE,
                FileLoader.MEDIA_DIR_FILES
        };
        for (int dirType : mediaDirs) {
            try {
                File d = FileLoader.getDirectory(dirType);
                addDirectoryFiles(d, out, seenDirs, 0);
            } catch (Throwable ignored) {
            }
        }
        try {
            addDirectoryFiles(context.getCacheDir(), out, seenDirs, 0);
        } catch (Throwable ignored) {
        }
        try {
            addDirectoryFiles(context.getExternalCacheDir(), out, seenDirs, 0);
        } catch (Throwable ignored) {
        }
        return out;
    }

    private static void addDirectoryFiles(File dir, ArrayList<File> out, Set<String> seenDirs, int depth) {
        if (dir == null || depth > 5 || !dir.exists() || !dir.isDirectory()) {
            return;
        }
        String canonical;
        try {
            canonical = dir.getCanonicalPath();
        } catch (Throwable t) {
            canonical = dir.getAbsolutePath();
        }
        if (!seenDirs.add(canonical)) {
            return;
        }
        File[] children = dir.listFiles();
        if (children == null) {
            return;
        }
        for (File child : children) {
            if (child == null) continue;
            if (child.isDirectory()) {
                addDirectoryFiles(child, out, seenDirs, depth + 1);
            } else if (child.isFile() && isSafeToDelete(child)) {
                out.add(child);
            }
        }
    }

    private static boolean isSafeToDelete(File file) {
        String name = file.getName().toLowerCase(Locale.US);
        if (name.equals(".nomedia")) return false;
        if (name.endsWith(".db") || name.endsWith(".db-wal") || name.endsWith(".db-shm")) return false;
        if (name.endsWith(".dat") || name.endsWith(".xml") || name.endsWith(".prefs")) return false;
        if (name.startsWith("quizgram_")) return false;
        return file.length() > 0;
    }

    private static String formatBytes(long bytes) {
        if (bytes < 1024L) {
            return bytes + " B";
        }
        double kb = bytes / 1024.0;
        if (kb < 1024.0) {
            return String.format(Locale.US, "%.0f KB", kb);
        }
        double mb = kb / 1024.0;
        if (mb < 1024.0) {
            return String.format(Locale.US, "%.1f MB", mb);
        }
        return String.format(Locale.US, "%.2f GB", mb / 1024.0);
    }
}
