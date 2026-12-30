package tw.nekomimi.nekogram.quizgram;

import android.Manifest;
import android.app.Activity;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioFormat;
import android.media.AudioRecord;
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
import java.io.RandomAccessFile;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Local real-time audio recorder for Telegram 1-on-1 calls, Voice Chats (VC),
 * Video Chats, and live study lectures.
 *
 * Uses a VoIP-safe AudioSource fallback chain on MediaRecorder (AAC .m4a), and
 * automatically falls back to AudioRecord PCM->WAV (.wav) if Android/HyperOS
 * rejects MediaRecorder while WebRTC holds the mic. Saves straight to Downloads/.
 */
public final class QuizGramCallRecorder {

    public static final int REQUEST_CODE_AUDIO = 9421;
    private static final int SAMPLE_RATE = 16000;

    private static final int[] AUDIO_SOURCES = {
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.DEFAULT,
            MediaRecorder.AudioSource.MIC,
            MediaRecorder.AudioSource.CAMCORDER
    };

    private static MediaRecorder recorder;
    private static AudioRecord audioRecord;
    private static Thread pcmThread;
    private static final AtomicBoolean pcmRunning = new AtomicBoolean(false);
    private static boolean usingWavFallback = false;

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
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(context, "Microphone permission required. Allow Mic in App Info > Permissions.", Toast.LENGTH_LONG).show();
            return false;
        }

        String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
        String lastErr = "audio source unavailable";

        // Attempt 1: MediaRecorder with VoIP-safe fallback chain (.m4a)
        for (int source : AUDIO_SOURCES) {
            MediaRecorder candidate = null;
            File out = new File(context.getCacheDir(), "quizgram_rec_" + stamp + ".m4a");
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    candidate = new MediaRecorder(context);
                } else {
                    //noinspection deprecation
                    candidate = new MediaRecorder();
                }
                candidate.setAudioSource(source);
                candidate.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
                candidate.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
                candidate.setAudioChannels(1);
                candidate.setAudioSamplingRate(SAMPLE_RATE);
                candidate.setAudioEncodingBitRate(64000);
                candidate.setOutputFile(out.getAbsolutePath());
                candidate.prepare();
                candidate.start();

                recorder = candidate;
                tempFile = out;
                usingWavFallback = false;
                recording = true;
                startElapsedMs = SystemClock.elapsedRealtime();
                Toast.makeText(context, "● Recording started (Speaker ON recommended for clearest VC/Call audio)", Toast.LENGTH_LONG).show();
                return true;
            } catch (Throwable t) {
                lastErr = t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName();
                if (candidate != null) {
                    try {
                        candidate.release();
                    } catch (Throwable ignored) {
                    }
                }
                //noinspection ResultOfMethodCallIgnored
                out.delete();
            }
        }

        // Attempt 2: AudioRecord PCM -> WAV fallback (works on HyperOS/Android 14 when MediaRecorder throws setAudioSource failed)
        for (int source : AUDIO_SOURCES) {
            try {
                int minBuf = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
                if (minBuf <= 0) {
                    minBuf = SAMPLE_RATE * 2;
                }
                final int bufferSize = Math.max(minBuf * 2, 4096);
                final AudioRecord ar = new AudioRecord(
                        source,
                        SAMPLE_RATE,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        bufferSize
                );
                if (ar.getState() != AudioRecord.STATE_INITIALIZED) {
                    ar.release();
                    continue;
                }
                final File outWav = new File(context.getCacheDir(), "quizgram_rec_" + stamp + ".wav");
                ar.startRecording();
                if (ar.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) {
                    ar.release();
                    continue;
                }

                audioRecord = ar;
                tempFile = outWav;
                usingWavFallback = true;
                pcmRunning.set(true);
                recording = true;
                startElapsedMs = SystemClock.elapsedRealtime();

                pcmThread = new Thread(() -> writePcmToWav(ar, outWav, bufferSize), "QuizGram-PcmRec");
                pcmThread.start();

                Toast.makeText(context, "● Recording started (HD WAV · Speaker ON for clearest VC/Call audio)", Toast.LENGTH_LONG).show();
                return true;
            } catch (Throwable t) {
                lastErr = t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName();
                if (audioRecord != null) {
                    try {
                        audioRecord.release();
                    } catch (Throwable ignored) {
                    }
                    audioRecord = null;
                }
            }
        }

        cleanupRecorder();
        Toast.makeText(context, "Recording failed: " + lastErr + " (Mic locked by system)", Toast.LENGTH_LONG).show();
        return false;
    }

    private static void writePcmToWav(AudioRecord ar, File outFile, int bufferSize) {
        FileOutputStream fos = null;
        long totalAudioLen = 0L;
        try {
            fos = new FileOutputStream(outFile);
            // Placeholder 44-byte WAV header
            fos.write(new byte[44]);
            byte[] buf = new byte[bufferSize];
            while (pcmRunning.get()) {
                int read = ar.read(buf, 0, buf.length);
                if (read > 0) {
                    fos.write(buf, 0, read);
                    totalAudioLen += read;
                }
            }
            fos.flush();
        } catch (Throwable ignored) {
        } finally {
            if (fos != null) {
                try {
                    fos.close();
                } catch (Throwable ignored) {
                }
            }
            try {
                if (outFile.exists() && totalAudioLen > 0) {
                    patchWavHeader(outFile, totalAudioLen, SAMPLE_RATE, 1, 16);
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private static void patchWavHeader(File file, long audioLen, int sampleRate, int channels, int bitsPerSample) throws Exception {
        long dataLen = audioLen + 36;
        long byteRate = (long) sampleRate * channels * bitsPerSample / 8;
        byte[] h = new byte[44];
        h[0] = 'R'; h[1] = 'I'; h[2] = 'F'; h[3] = 'F';
        h[4] = (byte) (dataLen & 0xff);
        h[5] = (byte) ((dataLen >> 8) & 0xff);
        h[6] = (byte) ((dataLen >> 16) & 0xff);
        h[7] = (byte) ((dataLen >> 24) & 0xff);
        h[8] = 'W'; h[9] = 'A'; h[10] = 'V'; h[11] = 'E';
        h[12] = 'f'; h[13] = 'm'; h[14] = 't'; h[15] = ' ';
        h[16] = 16; h[17] = 0; h[18] = 0; h[19] = 0;
        h[20] = 1; h[21] = 0;
        h[22] = (byte) channels; h[23] = 0;
        h[24] = (byte) (sampleRate & 0xff);
        h[25] = (byte) ((sampleRate >> 8) & 0xff);
        h[26] = (byte) ((sampleRate >> 16) & 0xff);
        h[27] = (byte) ((sampleRate >> 24) & 0xff);
        h[28] = (byte) (byteRate & 0xff);
        h[29] = (byte) ((byteRate >> 8) & 0xff);
        h[30] = (byte) ((byteRate >> 16) & 0xff);
        h[31] = (byte) ((byteRate >> 24) & 0xff);
        h[32] = (byte) (channels * bitsPerSample / 8); h[33] = 0;
        h[34] = (byte) bitsPerSample; h[35] = 0;
        h[36] = 'd'; h[37] = 'a'; h[38] = 't'; h[39] = 'a';
        h[40] = (byte) (audioLen & 0xff);
        h[41] = (byte) ((audioLen >> 8) & 0xff);
        h[42] = (byte) ((audioLen >> 16) & 0xff);
        h[43] = (byte) ((audioLen >> 24) & 0xff);

        RandomAccessFile raf = new RandomAccessFile(file, "rw");
        try {
            raf.seek(0);
            raf.write(h);
        } finally {
            raf.close();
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

        final boolean wasWav = usingWavFallback;
        final File captured = tempFile;
        tempFile = null;

        if (wasWav) {
            pcmRunning.set(false);
            if (audioRecord != null) {
                try {
                    audioRecord.stop();
                } catch (Throwable ignored) {
                }
            }
            if (pcmThread != null) {
                try {
                    pcmThread.join(1200L);
                } catch (Throwable ignored) {
                }
                pcmThread = null;
            }
            if (audioRecord != null) {
                try {
                    audioRecord.release();
                } catch (Throwable ignored) {
                }
                audioRecord = null;
            }
        } else {
            try {
                if (recorder != null) {
                    recorder.stop();
                }
            } catch (Throwable ignored) {
            } finally {
                cleanupRecorder();
            }
        }

        if (captured == null || !captured.exists() || captured.length() <= 44) {
            if (context != null) {
                Toast.makeText(context, "No audio captured.", Toast.LENGTH_SHORT).show();
            }
            return null;
        }

        String ext = wasWav ? ".wav" : ".m4a";
        String mime = wasWav ? "audio/wav" : "audio/mp4";
        String displayName = "QuizGram_Rec_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + ext;
        String savedPath = saveToDownloads(context, captured, displayName, mime);
        //noinspection ResultOfMethodCallIgnored
        captured.delete();
        if (context != null) {
            Toast.makeText(context, "Saved: " + savedPath, Toast.LENGTH_LONG).show();
        }
        return savedPath;
    }

    private static void cleanupRecorder() {
        pcmRunning.set(false);
        if (recorder != null) {
            try {
                recorder.release();
            } catch (Throwable ignored) {
            }
            recorder = null;
        }
        if (audioRecord != null) {
            try {
                audioRecord.release();
            } catch (Throwable ignored) {
            }
            audioRecord = null;
        }
        recording = false;
    }

    private static String saveToDownloads(Context context, File src, String displayName, String mimeType) {
        if (context != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                ContentResolver resolver = context.getContentResolver();
                ContentValues values = new ContentValues();
                values.put(MediaStore.Downloads.DISPLAY_NAME, displayName);
                values.put(MediaStore.Downloads.MIME_TYPE, mimeType);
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
