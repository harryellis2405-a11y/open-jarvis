package com.jarvis.assistant;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.os.*;
import android.util.Log;
import com.openwakeword.OpenWakeWord;

public class WakeWordService extends Service {
    public static final String ACTION_START = "com.jarvis.assistant.START_WAKE";
    public static final String ACTION_STOP = "com.jarvis.assistant.STOP_WAKE";
    private static final String CHANNEL = "jarvis_standby";
    private static final int NOTIFICATION_ID = 731;
    private OpenWakeWord detector;
    private boolean active = false;

    @Override public void onCreate() {
        super.onCreate();
        createChannel();
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopDetector();
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        }
        Notification notification = buildNotification();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
        startDetector();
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
                .setContentText("Sensitive on-device detection: “Hey JARVIS” • Tap to open")
                .setContentIntent(pending).setOngoing(true).setCategory(Notification.CATEGORY_SERVICE).build();
    }

    private void startDetector() {
        if (active) return;
        try {
            detector = new OpenWakeWord.Builder(this)
                    .setModel(OpenWakeWord.BuiltInModel.HEY_JARVIS)
                    .setThreshold(0.30f)
                    .setDebounceMs(2500L)
                    .build();
            active = true;
            detector.start(score -> {
                Log.i("JARVIS_WAKE", "Hey JARVIS detected, score=" + score);
                stopDetector();
                launchJarvis();
            });
        } catch (Exception error) {
            active = false;
            Log.e("JARVIS_WAKE", "Could not start on-device wake-word detector", error);
            stopSelf();
        }
    }

    private void launchJarvis() {
        Intent launch = new Intent(this, MainActivity.class);
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        launch.putExtra("jarvis_wake_detected", true);
        try { startActivity(launch); }
        catch (Exception error) { Log.w("JARVIS_WAKE", "Android blocked automatic activity launch; use standby notification", error); }
    }

    private void stopDetector() {
        active = false;
        if (detector != null) {
            try { detector.stop(); } catch (Exception ignored) { }
            try { detector.release(); } catch (Exception ignored) { }
            detector = null;
        }
    }

    @Override public void onTaskRemoved(Intent rootIntent) { super.onTaskRemoved(rootIntent); }

    @Override public void onDestroy() {
        stopDetector();
        super.onDestroy();
    }

    @Override public android.os.IBinder onBind(Intent intent) { return null; }
}
