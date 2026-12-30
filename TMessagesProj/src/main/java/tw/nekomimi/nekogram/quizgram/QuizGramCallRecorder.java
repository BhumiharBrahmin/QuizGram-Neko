package tw.nekomimi.nekogram.quizgram;

import android.Manifest;
import android.app.Activity;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import org.telegram.messenger.AndroidUtilities;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Local real-time audio recorder for Telegram 1-on-1 calls, Voice Chats (VC),
 * and live study lectures. Saves AAC .m4a recordings straight to public Downloads/.
 */
public final class QuizGramCallRecorder {

    public static final int REQUEST_CODE_AUDIO = 9421;

    private static MediaRecorder recorder;
    private static File tempFile;
    private static boolean recording = false;
    private static long startElapsedMs = 0L;
    private static final Handler handler = new Handler(Looper.getMainLooper());
    private static Runnable activeTick;

    private QuizGramCallRecorder() {
    }

    public static boolean isRecording() {
        return recording;
    }

    public static TextView createRecButton(Context context, Activity activity) {
        TextView btn = new TextView(context);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11.5f);
        btn.setTypeface(AndroidUtilities.bold());
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(AndroidUtilities.dp(10), AndroidUtilities.dp(4), AndroidUtilities.dp(10), AndroidUtilities.dp(4));
        styleRecButton(btn, recording);

        btn.setOnClickListener(v -> {
            if (isRecording()) {
                stopRecording(activity != null ? activity : context);
                styleRecButton(btn, false);
            } else {
                if (activity != null && ContextCompat.checkSelfPermission(activity, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    ActivityCompat.requestPermissions(activity, new String[]{Manifest.permission.RECORD_AUDIO}, REQUEST_CODE_AUDIO);
                    Toast.makeText(activity, "Allow microphone permission, then tap REC again.", Toast.LENGTH_SHORT).show();
                    return;
                }
                boolean ok = startRecording(activity != null ? activity : context);
                styleRecButton(btn, ok);
                if (ok) {
                    startTicking(btn);
                }
            }
        });

        if (recording) {
            startTicking(btn);
        }
        return btn;
    }

    private static void styleRecButton(TextView btn, boolean isRec) {
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setCornerRadius(AndroidUtilities.dp(14));
        if (isRec) {
            bg.setColor(0xFFD32F2F);
            btn.setTextColor(Color.WHITE);
            btn.setText("● REC");
        } else {
            bg.setColor(0x55000000);
            bg.setStroke(AndroidUtilities.dp(1), 0x88FFFFFF);
            btn.setTextColor(Color.WHITE);
            btn.setText("REC");
        }
        btn.setBackground(bg);
    }

    private static void startTicking(TextView btn) {
        if (activeTick != null) {
            handler.removeCallbacks(activeTick);
        }
        activeTick = new Runnable() {
            @Override
            public void run() {
                if (!recording) {
                    styleRecButton(btn, false);
                    return;
                }
                long sec = Math.max(0L, (SystemClock.elapsedRealtime() - startElapsedMs) / 1000L);
                btn.setText(String.format(Locale.US, "● %02d:%02d", sec / 60L, sec % 60L));
                handler.postDelayed(this, 1000L);
            }
        };
        handler.post(activeTick);
    }

    public static synchronized boolean startRecording(Context context) {
        if (context == null || recording) {
            return recording;
        }
        try {
            File cacheDir = context.getCacheDir();
            String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
            tempFile = new File(cacheDir, "quizgram_rec_" + stamp + ".m4a");

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                recorder = new MediaRecorder(context);
            } else {
                //noinspection deprecation
                recorder = new MediaRecorder();
            }
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC);
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            recorder.setAudioEncodingBitRate(96000);
            recorder.setAudioSamplingRate(44100);
            recorder.setOutputFile(tempFile.getAbsolutePath());
            recorder.prepare();
            recorder.start();

            recording = true;
            startElapsedMs = SystemClock.elapsedRealtime();
            Toast.makeText(context, "Recording started! (Tip: turn speaker ON for clearer two-way call/VC audio)", Toast.LENGTH_LONG).show();
            return true;
        } catch (Throwable t) {
            cleanupRecorder();
            Toast.makeText(context, "Recording failed: " + (t.getMessage() != null ? t.getMessage() : "mic busy"), Toast.LENGTH_LONG).show();
            return false;
        }
    }

    public static synchronized String stopRecording(Context context) {
        if (!recording) {
            return null;
        }
        recording = false;
        if (activeTick != null) {
            handler.removeCallbacks(activeTick);
            activeTick = null;
        }
        File captured = tempFile;
        tempFile = null;

        try {
            if (recorder != null) {
                recorder.stop();
            }
        } catch (Throwable ignored) {
        } finally {
            cleanupRecorder();
        }

        if (captured == null || !captured.exists() || captured.length() == 0) {
            if (context != null) {
                Toast.makeText(context, "No audio captured.", Toast.LENGTH_SHORT).show();
            }
            return null;
        }

        String displayName = "QuizGram_Rec_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + ".m4a";
        String savedPath = saveToDownloads(context, captured, displayName);
        //noinspection ResultOfMethodCallIgnored
        captured.delete();
        if (context != null) {
            Toast.makeText(context, "Saved: " + savedPath, Toast.LENGTH_LONG).show();
        }
        return savedPath;
    }

    private static void cleanupRecorder() {
        if (recorder != null) {
            try {
                recorder.release();
            } catch (Throwable ignored) {
            }
            recorder = null;
        }
        recording = false;
    }

    private static String saveToDownloads(Context context, File src, String displayName) {
        if (context != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                ContentResolver resolver = context.getContentResolver();
                ContentValues values = new ContentValues();
                values.put(MediaStore.Downloads.DISPLAY_NAME, displayName);
                values.put(MediaStore.Downloads.MIME_TYPE, "audio/mp4");
                values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                Uri uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                if (uri != null) {
                    InputStream is = null;
                    OutputStream os = null;
                    try {
                        is = new FileInputStream(src);
                        os = resolver.openOutputStream(uri, "wt");
                        if (os != null) {
                            byte[] buf = new byte[8192];
                            int n;
                            while ((n = is.read(buf)) > 0) {
                                os.write(buf, 0, n);
                            }
                            os.flush();
                            return "Downloads/" + displayName;
                        }
                    } finally {
                        if (is != null) is.close();
                        if (os != null) os.close();
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        try {
            File ext = context != null ? context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) : null;
            if (ext != null) {
                if (!ext.exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    ext.mkdirs();
                }
                File out = new File(ext, displayName);
                InputStream is = new FileInputStream(src);
                OutputStream os = new FileOutputStream(out);
                try {
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = is.read(buf)) > 0) {
                        os.write(buf, 0, n);
                    }
                    os.flush();
                    return out.getAbsolutePath();
                } finally {
                    is.close();
                    os.close();
                }
            }
        } catch (Throwable ignored) {
        }
        return "Save failed";
    }
}
