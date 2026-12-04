package com.jarvis.assistant;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;

public class MainActivity extends Activity implements TextToSpeech.OnInitListener {
    private static final int AUDIO_PERMISSION = 41;
    private static final String PREFS = "jarvis_memory";
    private static final String HISTORY = "conversation";
    private LinearLayout conversation;
    private TextView status;
    private SpeechRecognizer recognizer;
    private TextToSpeech speech;
    private SharedPreferences memory;
    private boolean speechReady = false;
    private boolean listening = false;
    private boolean screenActive = true;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final int cyan = Color.rgb(73, 220, 255);
    private final int muted = Color.rgb(145, 177, 194);
    private final int background = Color.rgb(4, 12, 22);

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(background);
        getWindow().setNavigationBarColor(background);
        memory = getSharedPreferences(PREFS, MODE_PRIVATE);
        speech = new TextToSpeech(this, this);
        buildInterface();
        restoreHistory();
        addLine("JARVIS", "Systems online. Standing by for your command.");
        startWakeService();
        String firstCommand = getIntent().getStringExtra("jarvis_wake_command");
        if (firstCommand != null && !firstCommand.isEmpty()) handleCommand(firstCommand);
        if (Build.VERSION.SDK_INT >= 23 && checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, AUDIO_PERMISSION);
        } else {
            startListening();
        }
    }

    private void buildInterface() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(22), dp(20), dp(16));
        root.setBackgroundColor(background);

        TextView brand = new TextView(this);
        brand.setText("J.A.R.V.I.S");
        brand.setTextColor(cyan);
        brand.setTextSize(25);
        brand.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        brand.setGravity(Gravity.CENTER);
        root.addView(brand, new LinearLayout.LayoutParams(-1, dp(42)));

        TextView subtitle = new TextView(this);
        subtitle.setText("TACTICAL ASSISTANT SYSTEM  /  MK I");
        subtitle.setTextColor(muted);
        subtitle.setTextSize(10);
        subtitle.setGravity(Gravity.CENTER);
        root.addView(subtitle, new LinearLayout.LayoutParams(-1, dp(26)));

        View line = new View(this);
        line.setBackgroundColor(Color.rgb(20, 75, 98));
        LinearLayout.LayoutParams lineParams = new LinearLayout.LayoutParams(-1, dp(1));
        lineParams.setMargins(0, dp(12), 0, dp(12));
        root.addView(line, lineParams);

        status = new TextView(this);
        status.setText("●  SYSTEM ONLINE  /  STANDBY");
        status.setTextColor(cyan);
        status.setTextSize(11);
        status.setGravity(Gravity.CENTER);
        root.addView(status, new LinearLayout.LayoutParams(-1, dp(28)));

        ScrollView scroll = new ScrollView(this);
        conversation = new LinearLayout(this);
        conversation.setOrientation(LinearLayout.VERTICAL);
        conversation.setPadding(0, dp(8), 0, dp(12));
        scroll.addView(conversation);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        TextView wakeHint = new TextView(this);
        wakeHint.setText("WAKE WORD ACTIVE  •  “HEY JARVIS”");
        wakeHint.setTextColor(cyan);
        wakeHint.setTextSize(12);
        wakeHint.setGravity(Gravity.CENTER);
        root.addView(wakeHint, new LinearLayout.LayoutParams(-1, dp(58)));

        Button standby = makeButton("DISABLE MICROPHONE STANDBY");\n        standby.setTextSize(10);\n        standby.setOnClickListener(v -> { stopWakeService(); status.setText("MICROPHONE STANDBY OFF"); });\n        LinearLayout.LayoutParams standbyParams = new LinearLayout.LayoutParams(-1, dp(42));\n        root.addView(standby, standbyParams);\n\n        Button clear = makeButton("CLEAR CONVERSATION");
        clear.setTextSize(10);
        clear.setOnClickListener(v -> {
            conversation.removeAllViews();
            memory.edit().remove(HISTORY).apply();
            respond("Conversation cleared. My saved conversation history has been reset.");
        });
        LinearLayout.LayoutParams clearParams = new LinearLayout.LayoutParams(-1, dp(40));
        clearParams.setMargins(0, dp(8), 0, 0);
        root.addView(clear, clearParams);
        setContentView(root);
    }

    private Button makeButton(String label) {
        Button button = new Button(this);
        button.setText(label);
        button.setTextColor(cyan);
        button.setTextSize(14);
        button.setAllCaps(false);
        button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.rgb(10, 35, 52)));
        return button;
    }

    private void startWakeService() {\n        Intent service = new Intent(this, WakeWordService.class);\n        service.setAction(WakeWordService.ACTION_START);\n        if (Build.VERSION.SDK_INT >= 26) startForegroundService(service); else startService(service);\n    }\n\n    private void stopWakeService() {\n        Intent service = new Intent(this, WakeWordService.class);\n        service.setAction(WakeWordService.ACTION_STOP);\n        startService(service);\n    }\n\n    @Override protected void onNewIntent(Intent intent) {\n        super.onNewIntent(intent);\n        setIntent(intent);\n        String command = intent.getStringExtra("jarvis_wake_command");\n        if (command != null && !command.isEmpty()) handleCommand(command);\n        else status.setText("●  SYSTEM ONLINE  /  STANDBY");\n    }\n\n    private void startListening() {
        if (Build.VERSION.SDK_INT >= 23 && checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, AUDIO_PERMISSION);
            return;
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            status.setText("SPEECH RECOGNITION UNAVAILABLE");
            respond("Speech recognition is not available on this device. Please enable a speech recognition service in Android settings.");
            return;
        }
        try {
            if (recognizer != null) recognizer.destroy();
            recognizer = SpeechRecognizer.createSpeechRecognizer(this);
            recognizer.setRecognitionListener(new RecognitionListener() {
                @Override public void onReadyForSpeech(Bundle params) { listening = true; status.setText("LISTENING FOR “HEY JARVIS”"); }
                @Override public void onBeginningOfSpeech() { status.setText("I'M LISTENING"); }
                @Override public void onRmsChanged(float rmsdB) { }
                @Override public void onBufferReceived(byte[] buffer) { }
                @Override public void onEndOfSpeech() { status.setText("PROCESSING…"); }
                @Override public void onError(int error) {
                    listening = false;
                    status.setText("RE-ARMING WAKE WORD…");
                    scheduleListening(900);
                }
                @Override public void onResults(Bundle results) {
                    listening = false;
                    ArrayList<String> matches = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (matches != null && !matches.isEmpty()) processWakePhrase(matches.get(0));
                    else status.setText("LISTENING FOR “HEY JARVIS”");
                    scheduleListening(3000);
                }
                @Override public void onPartialResults(Bundle partialResults) { }
                @Override public void onEvent(int eventType, Bundle params) { }
            });
            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-GB");
            intent.putExtra(RecognizerIntent.EXTRA_PROMPT, "Say Hey JARVIS");
            intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false);
            intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
            recognizer.startListening(intent);
        } catch (Exception ex) {
            listening = false;
            status.setText("WAKE WORD UNAVAILABLE");
            scheduleListening(2500);
        }
    }

    private void processWakePhrase(String raw) {
        String spoken = raw == null ? "" : raw.trim();
        String lower = spoken.toLowerCase(Locale.UK);
        String[] wakeWords = {"hey jarvis", "hi jarvis", "okay jarvis", "ok jarvis", "jarvis"};
        boolean activated = false;
        String command = spoken;
        for (String wake : wakeWords) {
            int at = lower.indexOf(wake);
            if (at >= 0) {
                command = spoken.substring(at + wake.length()).trim();
                activated = true;
                break;
            }
        }
        if (!activated) {
            status.setText("LISTENING FOR “HEY JARVIS”");
            return;
        }
        if (command.startsWith(",") || command.startsWith(".")) command = command.substring(1).trim();
        if (command.isEmpty()) {
            respond("Yes? I'm listening.");
        } else {
            handleCommand(command);
        }
    }

    private void scheduleListening(long delayMs) {
        handler.removeCallbacksAndMessages(null);
        handler.postDelayed(() -> {
            if (screenActive && !isFinishing() && !listening) startListening();
        }, delayMs);
    }

    private void handleCommand(String raw) {
        String command = raw == null ? "" : raw.trim();
        if (command.isEmpty()) return;
        addLine("YOU", command);
        String lower = command.toLowerCase(Locale.UK);
        if (lower.contains("what time") || lower.equals("time")) {
            respond("The time is " + new SimpleDateFormat("h:mm a", Locale.UK).format(new Date()) + ".");
        } else if (lower.contains("what date") || lower.contains("today's date") || lower.equals("date")) {
            respond("Today is " + new SimpleDateFormat("EEEE, d MMMM yyyy", Locale.UK).format(new Date()) + ".");
        } else if (lower.contains("open settings") || lower.equals("settings")) {
            respond("Opening Android settings.");
            startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS));
        } else if (lower.contains("hello") || lower.equals("hi")) {
            respond("Hello. It's good to hear from you. What can I do for you?");
        } else if (lower.contains("your name") || lower.contains("who are you")) {
            respond("I am JARVIS, your personal assistant. My current edition runs locally on your phone and uses its built-in speech services.");
        } else if (lower.contains("how are you")) {
            respond("All systems are operational. Thank you for asking.");
        } else if (lower.contains("remember")) {
            String note = command.replaceFirst("(?i)remember( that)?", "").trim();
            if (note.isEmpty()) respond("What would you like me to remember?");
            else {
                memory.edit().putString("note", note).apply();
                respond("Understood. I've saved that on this device.");
            }
        } else if (lower.contains("what do you remember")) {
            String note = memory.getString("note", "");
            respond(note.isEmpty() ? "I don't have a saved note yet." : "You asked me to remember: " + note);
        } else if (lower.contains("stop talking") || lower.equals("be quiet")) {
            if (speech != null) speech.stop();
            addLine("JARVIS", "Of course.");
        } else {
            respond("I heard you say: " + command + ". My offline assistant functions are active, but open-ended AI answers need a model. I can still tell the time and date, open Android settings, and remember notes on this phone.");
        }
    }

    private void respond(String message) {
        addLine("JARVIS", message);
        if (speechReady && speech != null) speech.speak(message, TextToSpeech.QUEUE_FLUSH, null, "jarvis_reply");
    }

    private void addLine(String speaker, String message) {
        TextView item = new TextView(this);
        item.setText(speaker + "\n" + message);
        item.setTextColor(speaker.equals("JARVIS") ? Color.rgb(218, 238, 248) : cyan);
        item.setTextSize(15);
        item.setLineSpacing(dp(3), 1f);
        item.setPadding(dp(12), dp(10), dp(12), dp(10));
        item.setBackgroundColor(Color.rgb(8, 24, 38));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.setMargins(0, 0, 0, dp(9));
        conversation.addView(item, params);
        String old = memory.getString(HISTORY, "");
        String updated = old + speaker + ": " + message + "\n";
        if (updated.length() > 6000) updated = updated.substring(updated.length() - 6000);
        memory.edit().putString(HISTORY, updated).apply();
    }

    private void restoreHistory() {
        String saved = memory.getString(HISTORY, "");
        if (saved == null || saved.trim().isEmpty()) return;
        String[] lines = saved.split("\\n");
        for (String line : lines) {
            int split = line.indexOf(": ");
            if (split > 0) addLine(line.substring(0, split), line.substring(split + 2));
        }
    }

    @Override public void onInit(int result) {
        if (result == TextToSpeech.SUCCESS) {
            int language = speech.setLanguage(Locale.UK);
            speechReady = language != TextToSpeech.LANG_MISSING_DATA && language != TextToSpeech.LANG_NOT_SUPPORTED;
            if (speechReady) {
                speech.setSpeechRate(0.88f);
                speech.setPitch(0.88f);
            }
        }
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == AUDIO_PERMISSION) {
            if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) startWakeService();
            else Toast.makeText(this, "Microphone permission is needed for hands-free wake word control.", Toast.LENGTH_LONG).show();
        }
    }

    private int dp(int value) { return (int) (value * getResources().getDisplayMetrics().density + 0.5f); }

    @Override protected void onPause() {
        super.onPause();
        screenActive = false;
        handler.removeCallbacksAndMessages(null);
        if (recognizer != null) { recognizer.cancel(); listening = false; }
    }

    @Override protected void onResume() {
        super.onResume();
        screenActive = true;
        if (Build.VERSION.SDK_INT < 23 || checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
            scheduleListening(500);
    }

    @Override protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (recognizer != null) { recognizer.destroy(); recognizer = null; }
        if (speech != null) { speech.stop(); speech.shutdown(); speech = null; }
        super.onDestroy();
    }
}
