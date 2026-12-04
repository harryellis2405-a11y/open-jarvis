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

    @Override public void onCreate() {
        super.onCreate();
        handler = new Handler(Looper.getMainLooper());
        createChannel();
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            active = false;
            if (recognizer != null) { recognizer.cancel(); recognizer.destroy(); recognizer = null; }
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
        scheduleListen(400);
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
        if (handler != null) handler.postDelayed(this::listen, delay);
    }

    private void listen() {
        if (!active || !SpeechRecognizer.isRecognitionAvailable(this)) return;
        try {
            if (recognizer != null) { recognizer.destroy(); recognizer = null; }
            recognizer = SpeechRecognizer.createSpeechRecognizer(this);
            recognizer.setRecognitionListener(new RecognitionListener() {
                @Override public void onReadyForSpeech(Bundle b) { }
                @Override public void onBeginningOfSpeech() { }
                @Override public void onRmsChanged(float v) { }
                @Override public void onBufferReceived(byte[] b) { }
                @Override public void onEndOfSpeech() { }
                @Override public void onError(int error) { retry(1000); }
                @Override public void onResults(Bundle b) {
                    ArrayList<String> matches = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (matches != null && !matches.isEmpty()) detect(matches.get(0));
                    retry(450);
                }
                @Override public void onPartialResults(Bundle b) { }
                @Override public void onEvent(int e, Bundle b) { }
            });
            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-GB");
            intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
            intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false);
            recognizer.startListening(intent);
        } catch (Exception e) { retry(2000); }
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

    private void retry(long delay) {
        if (handler != null) {
            handler.removeCallbacksAndMessages(null);
            if (active) handler.postDelayed(this::listen, delay);
        }
    }

    @Override public void onTaskRemoved(Intent rootIntent) {
        // Foreground service is intentionally retained when the launcher task is swiped away.
        super.onTaskRemoved(rootIntent);
    }

    @Override public void onDestroy() {
        active = false;
        if (handler != null) handler.removeCallbacksAndMessages(null);
        if (recognizer != null) { recognizer.destroy(); recognizer = null; }
        super.onDestroy();
    }

    @Override public android.os.IBinder onBind(Intent intent) { return null; }
}