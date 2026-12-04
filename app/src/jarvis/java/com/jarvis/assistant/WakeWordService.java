package com.jarvis.assistant;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.os.*;
import android.speech.*;
import java.util.*;

public class WakeWordService extends Service {
    public static final String ACTION_START = "com.jarvis.assistant.START_WAKE";
    public static final String ACTION_STOP = "com.jarvis.assistant.STOP_WAKE";
    private static final String CHANNEL = "jarvis_standby";
    private static final int NOTIFICATION_ID = 731;
    private SpeechRecognizer recognizer;
    private Handler handler;
    private boolean active = false;
    private boolean listening = false;

    @Override public void onCreate() {
        super.onCreate();
        handler = new Handler(Looper.getMainLooper());
        createChannel();
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            active = false;
            handler.removeCallbacksAndMessages(null);
            destroyRecognizer();
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        }
        active = true;
        Notification notification = buildNotification();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
        scheduleListen(700);
        return START_STICKY;
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(CHANNEL, "JARVIS standby microphone", NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("Visible notification while JARVIS listens for its wake phrase.");
            channel.setShowBadge(false);
            ((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(channel);
        }
    }

    private Notification buildNotification() {
        Intent open = new Intent(this, MainActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pending = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
        return builder.setSmallIcon(android.R.drawable.ic_lock_silent_mode_off)
                .setContentTitle("JARVIS is on standby")
                .setContentText("Listening for “Hey JARVIS” • Tap to open")
                .setContentIntent(pending).setOngoing(true).setCategory(Notification.CATEGORY_SERVICE).build();
    }

    private void scheduleListen(long delay) {
        if (handler != null && active) {
            handler.removeCallbacks(listenRunnable);
            handler.postDelayed(listenRunnable, delay);
        }
    }

    private final Runnable listenRunnable = this::listen;

    private void ensureRecognizer() {
        if (recognizer != null || !SpeechRecognizer.isRecognitionAvailable(this)) return;
        recognizer = SpeechRecognizer.createSpeechRecognizer(this);
        recognizer.setRecognitionListener(new RecognitionListener() {
            @Override public void onReadyForSpeech(Bundle b) { listening = true; }
            @Override public void onBeginningOfSpeech() { }
            @Override public void onRmsChanged(float v) { }
            @Override public void onBufferReceived(byte[] b) { }
            @Override public void onEndOfSpeech() { listening = false; }
            @Override public void onError(int error) {
                listening = false;
                if (active) scheduleListen(error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ? 1800 : 1200);
            }
            @Override public void onResults(Bundle b) {
                listening = false;
                ArrayList<String> matches = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (matches != null) {
                    for (String match : matches) {
                        if (containsWakePhrase(match)) {
                            detect(match);
                            break;
                        }
                    }
                }
                if (active) scheduleListen(900);
            }
            @Override public void onPartialResults(Bundle b) { }
            @Override public void onEvent(int e, Bundle b) { }
        });
    }

    private void listen() {
        if (!active || listening) return;
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            scheduleListen(5000);
            return;
        }
        try {
            ensureRecognizer();
            if (recognizer == null) {
                scheduleListen(5000);
                return;
            }
            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-GB");
            intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3);
            intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
            // Ask the speech provider to keep each capture session open through
            // long pauses, reducing repeated microphone release/reacquisition.
            intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 60000L);
            intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 60000L);
            intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 60000L);
            intent.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true);
            recognizer.startListening(intent);
            listening = true;
        } catch (Exception e) {
            listening = false;
            scheduleListen(2000);
        }
    }

    private boolean containsWakePhrase(String spoken) {
        if (spoken == null) return false;
        String lower = spoken.toLowerCase(Locale.UK);
        return lower.contains("hey jarvis") || lower.contains("hi jarvis")
                || lower.contains("okay jarvis") || lower.contains("ok jarvis")
                || lower.equals("jarvis") || lower.startsWith("jarvis ");
    }

    private void detect(String spoken) {
        String lower = spoken == null ? "" : spoken.toLowerCase(Locale.UK);
        String[] wake = {"hey jarvis", "hi jarvis", "okay jarvis", "ok jarvis", "jarvis"};
        for (String phrase : wake) {
            int index = lower.indexOf(phrase);
            if (index >= 0) {
                String command = spoken.substring(index + phrase.length()).trim();
                if (command.startsWith(",") || command.startsWith(".")) command = command.substring(1).trim();
                Intent launch = new Intent(this, MainActivity.class);
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                launch.putExtra("jarvis_wake_command", command);
                try { startActivity(launch); } catch (Exception ignored) { }
                break;
            }
        }
    }

    private void destroyRecognizer() {
        listening = false;
        if (recognizer != null) {
            try { recognizer.cancel(); } catch (Exception ignored) { }
            try { recognizer.destroy(); } catch (Exception ignored) { }
            recognizer = null;
        }
    }

    @Override public void onTaskRemoved(Intent rootIntent) {
        super.onTaskRemoved(rootIntent);
    }

    @Override public void onDestroy() {
        active = false;
        if (handler != null) handler.removeCallbacksAndMessages(null);
        destroyRecognizer();
        super.onDestroy();
    }

    @Override public android.os.IBinder onBind(Intent intent) { return null; }
}
