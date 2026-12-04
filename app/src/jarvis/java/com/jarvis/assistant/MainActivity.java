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
import android.widget.EditText;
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
    private TextView reactor;
    private EditText messageInput;
    private android.animation.ValueAnimator reactorAnimator;
    private SpeechRecognizer recognizer;
    private JarvisBrain brain;
    private final StringBuilder aiReplyBuffer = new StringBuilder();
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
        brain = new JarvisBrain(this, new JarvisBrain.Listener() {
            @Override public void onStatus(String message) { setStatus(message); }
            @Override public void onReady() {
                setStatus("LOCAL AI ONLINE • READY");
                addLine("JARVIS", "My local intelligence is online. At your service.");
            }
            @Override public void onReplyChunk(String chunk) { aiReplyBuffer.append(chunk); }
            @Override public void onReplyComplete(String reply) {
                String answer = reply == null || reply.trim().isEmpty() ? "I beg your pardon, I did not formulate a response." : reply.trim();
                addLine("JARVIS", answer);
                if (speechReady && speech != null) speech.speak(answer, TextToSpeech.QUEUE_FLUSH, null, "jarvis_ai_reply");
                aiReplyBuffer.setLength(0);
                setStatus("LOCAL AI ONLINE • STANDBY");
            }
            @Override public void onError(String message) {
                addLine("JARVIS", message);
                if (speechReady && speech != null) speech.speak(message, TextToSpeech.QUEUE_FLUSH, null, "jarvis_ai_error");
                setStatus("LOCAL AI NEEDS ATTENTION");
            }
        });
        brain.start();
        String firstCommand = getIntent().getStringExtra("jarvis_wake_command");
        if (firstCommand != null && !firstCommand.isEmpty()) handleCommand(firstCommand);
        else if (getIntent().getBooleanExtra("jarvis_wake_detected", false)) {
            handler.postDelayed(this::captureSpokenCommand, 450);
        }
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
        root.setPadding(dp(18), dp(18), dp(18), dp(14));
        root.setBackgroundColor(Color.rgb(3, 9, 18));

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setOrientation(LinearLayout.HORIZONTAL);
        TextView brand = hudText("J.A.R.V.I.S", 22, cyan, true);
        top.addView(brand, new LinearLayout.LayoutParams(0, dp(42), 1f));
        TextView version = hudText("MK II / PERSONAL SYSTEM", 9, muted, true);
        version.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        top.addView(version);
        root.addView(top);

        View rule = new View(this);
        rule.setBackgroundColor(Color.rgb(22, 91, 119));
        root.addView(rule, new LinearLayout.LayoutParams(-1, dp(1)));

        LinearLayout core = hudPanel();
        core.setGravity(Gravity.CENTER);
        core.setPadding(dp(14), dp(15), dp(14), dp(15));
        LinearLayout.LayoutParams coreParams = new LinearLayout.LayoutParams(-1, dp(174));
        coreParams.setMargins(0, dp(14), 0, dp(12));
        root.addView(core, coreParams);
        core.addView(hudText("ARC REACTOR / CORE SYSTEM", 10, muted, true));
        reactor = hudText("◉", 66, cyan, false);
        reactor.setGravity(Gravity.CENTER);
        core.addView(reactor, new LinearLayout.LayoutParams(-1, dp(86)));
        status = hudText("SYSTEM ONLINE • STANDBY", 11, cyan, true);
        status.setGravity(Gravity.CENTER);
        core.addView(status);

        LinearLayout telemetry = new LinearLayout(this);
        telemetry.setOrientation(LinearLayout.HORIZONTAL);
        telemetry.setGravity(Gravity.CENTER);
        addTelemetry(telemetry, "VOICE", "EN-GB");
        addTelemetry(telemetry, "MODE", "LOCAL");
        addTelemetry(telemetry, "MEMORY", "ON DEVICE");
        LinearLayout.LayoutParams telemetryParams = new LinearLayout.LayoutParams(-1, dp(66));
        telemetryParams.setMargins(0, 0, 0, dp(12));
        root.addView(telemetry, telemetryParams);

        LinearLayout comms = hudPanel();
        comms.setOrientation(LinearLayout.VERTICAL);
        comms.setPadding(dp(12), dp(10), dp(12), dp(8));
        comms.addView(hudText("SECURE COMMUNICATIONS / LIVE TRANSCRIPT", 10, cyan, true),
                new LinearLayout.LayoutParams(-1, dp(26)));
        ScrollView scroll = new ScrollView(this);
        conversation = new LinearLayout(this);
        conversation.setOrientation(LinearLayout.VERTICAL);
        conversation.setPadding(0, dp(6), 0, dp(10));
        scroll.addView(conversation);
        comms.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        root.addView(comms, new LinearLayout.LayoutParams(-1, 0, 1f));

        TextView wakeHint = hudText("VOICE INTERFACE • SAY “HEY JARVIS”", 10, cyan, true);
        wakeHint.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams hintParams = new LinearLayout.LayoutParams(-1, dp(42));
        hintParams.setMargins(0, dp(8), 0, 0);
        root.addView(wakeHint, hintParams);

        LinearLayout inputRow = new LinearLayout(this);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);
        messageInput = new EditText(this);
        messageInput.setSingleLine(true);
        messageInput.setTextColor(Color.rgb(218, 238, 248));
        messageInput.setHintTextColor(muted);
        messageInput.setHint("Type a message to JARVIS…");
        messageInput.setTextSize(14);
        messageInput.setPadding(dp(12), 0, dp(8), 0);
        messageInput.setBackground(hudPanel().getBackground());
        inputRow.addView(messageInput, new LinearLayout.LayoutParams(0, dp(48), 1f));
        Button send = makeButton("SEND");
        send.setTextSize(11);
        LinearLayout.LayoutParams sendParams = new LinearLayout.LayoutParams(dp(82), dp(48));
        sendParams.setMargins(dp(8), 0, 0, 0);
        inputRow.addView(send, sendParams);
        send.setOnClickListener(v -> sendTypedCommand());
        messageInput.setOnEditorActionListener((v, actionId, event) -> {
            sendTypedCommand();
            return true;
        });
        LinearLayout.LayoutParams inputParams = new LinearLayout.LayoutParams(-1, dp(50));
        inputParams.setMargins(0, dp(6), 0, dp(6));
        root.addView(inputRow, inputParams);

        Button standby = makeButton("DISABLE LISTENING");
        standby.setTextSize(11);
        standby.setOnClickListener(v -> { stopWakeService(); status.setText("MICROPHONE STANDBY OFF"); });
        root.addView(standby, new LinearLayout.LayoutParams(-1, dp(42)));

        Button clear = makeButton("CLEAR TRANSCRIPT");
        clear.setTextSize(10);
        clear.setOnClickListener(v -> {
            conversation.removeAllViews();
            memory.edit().remove(HISTORY).apply();
            respond("Transcript cleared. Your saved note remains available.");
        });
        LinearLayout.LayoutParams clearParams = new LinearLayout.LayoutParams(-1, dp(38));
        clearParams.setMargins(0, dp(7), 0, 0);
        root.addView(clear, clearParams);
        setContentView(root);
        reactorAnimator = android.animation.ValueAnimator.ofFloat(0.94f, 1.04f);
        reactorAnimator.setDuration(1500);
        reactorAnimator.setRepeatMode(android.animation.ValueAnimator.REVERSE);
        reactorAnimator.setRepeatCount(android.animation.ValueAnimator.INFINITE);
        reactorAnimator.addUpdateListener(a -> {
            if (reactor != null) {
                float scale = (Float) a.getAnimatedValue();
                reactor.setScaleX(scale);
                reactor.setScaleY(scale);
            }
        });
        reactorAnimator.start();
    }

    private TextView hudText(String value, int size, int colour, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextColor(colour);
        view.setTextSize(size);
        view.setLetterSpacing(0.10f);
        view.setTypeface(Typeface.create("sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
        return view;
    }

    private LinearLayout hudPanel() {
        LinearLayout panel = new LinearLayout(this);
        android.graphics.drawable.GradientDrawable shape = new android.graphics.drawable.GradientDrawable();
        shape.setColor(Color.rgb(7, 22, 36));
        shape.setCornerRadius(dp(9));
        shape.setStroke(dp(1), Color.rgb(18, 74, 98));
        panel.setBackground(shape);
        return panel;
    }

    private void addTelemetry(LinearLayout parent, String heading, String value) {
        LinearLayout cell = hudPanel();
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER);
        cell.addView(hudText(heading, 8, muted, true));
        cell.addView(hudText(value, 10, cyan, true));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1f);
        p.setMargins(dp(3), 0, dp(3), 0);
        parent.addView(cell, p);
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

    private void startWakeService() {
        Intent service = new Intent(this, WakeWordService.class);
        service.setAction(WakeWordService.ACTION_START);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(service); else startService(service);
    }

    private void stopWakeService() {
        Intent service = new Intent(this, WakeWordService.class);
        service.setAction(WakeWordService.ACTION_STOP);
        startService(service);
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        String command = intent.getStringExtra("jarvis_wake_command");
        if (command != null && !command.isEmpty()) handleCommand(command);
        else if (intent.getBooleanExtra("jarvis_wake_detected", false)) captureSpokenCommand();
        else status.setText("●  SYSTEM ONLINE  /  STANDBY");
    }

    private void startListening() {
        if (Build.VERSION.SDK_INT >= 23 && checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, AUDIO_PERMISSION);
            return;
        }
        startWakeService();
        setStatus("WAKE WORD STANDBY • SAY “HEY JARVIS”");
    }

    private void captureSpokenCommand() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            respond("Speech recognition is unavailable on this device.");
            return;
        }
        try {
            if (recognizer != null) { recognizer.destroy(); recognizer = null; }
            recognizer = SpeechRecognizer.createSpeechRecognizer(this);
            recognizer.setRecognitionListener(new RecognitionListener() {
                @Override public void onReadyForSpeech(Bundle params) { setStatus("WAKE WORD RECOGNISED • LISTENING"); }
                @Override public void onBeginningOfSpeech() { setStatus("VOICE COMMAND RECEIVED"); }
                @Override public void onRmsChanged(float rmsdB) { }
                @Override public void onBufferReceived(byte[] buffer) { }
                @Override public void onEndOfSpeech() { setStatus("PROCESSING COMMAND…"); }
                @Override public void onError(int error) {
                    setStatus("READY • SAY “HEY JARVIS” AGAIN");
                    if (speech != null && speechReady) speech.speak("I didn't catch that. Please try again.", TextToSpeech.QUEUE_FLUSH, null, "jarvis_retry");
                    if (recognizer != null) { recognizer.destroy(); recognizer = null; }
                    handler.postDelayed(() -> { if (!isFinishing()) startListening(); }, 1800);
                }
                @Override public void onResults(Bundle results) {
                    ArrayList<String> matches = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    String command = matches == null || matches.isEmpty() ? "" : matches.get(0);
                    if (recognizer != null) { recognizer.destroy(); recognizer = null; }
                    if (command.trim().isEmpty()) respond("I didn't catch that. Please try again.");
                    else handleCommand(command);
                    handler.postDelayed(() -> { if (!isFinishing()) startListening(); }, 2200);
                }
                @Override public void onPartialResults(Bundle partialResults) { }
                @Override public void onEvent(int eventType, Bundle params) { }
            });
            Intent request = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            request.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            request.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-GB");
            request.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
            request.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true);
            recognizer.startListening(request);
        } catch (Exception error) {
            setStatus("VOICE INPUT UNAVAILABLE");
            respond("I'm unable to access speech recognition at present.");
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
            setStatus("LISTENING FOR “HEY JARVIS”");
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
        } else if (brain != null && brain.isReady()) {
            aiReplyBuffer.setLength(0);
            setStatus("JARVIS IS THINKING…");
            brain.send(command);
        } else {
            respond("My local intelligence is still initialising. Please give me a moment, sir.");
        }
    }

    private void sendTypedCommand() {
        if (messageInput == null) return;
        String message = messageInput.getText().toString().trim();
        if (message.isEmpty()) return;
        messageInput.setText("");
        setStatus("TEXT COMMAND RECEIVED • PROCESSING");
        handleCommand(message);
    }

    private void setStatus(String message) {
        if (status != null) status.setText(message);
        if (reactor != null) {
            String state = message == null ? "" : message.toUpperCase(Locale.UK);
            boolean active = state.contains("RECOGNISED") || state.contains("LISTENING")
                    || state.contains("RECEIVED") || state.contains("THINKING")
                    || state.contains("PROCESSING") || state.contains("SPEAKING");
            reactor.setText(active ? "◉" : "◎");
            reactor.setTextColor(active ? Color.rgb(73, 245, 255) : cyan);
            float scale = active ? 1.16f : 1.0f;
            reactor.animate().scaleX(scale).scaleY(scale).setDuration(active ? 180 : 350).start();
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
                speech.setOnUtteranceProgressListener(new android.speech.tts.UtteranceProgressListener() {
                    @Override public void onStart(String utteranceId) {
                        handler.post(() -> setStatus("JARVIS SPEAKING…"));
                    }
                    @Override public void onDone(String utteranceId) {
                        handler.post(() -> setStatus("LOCAL AI ONLINE • STANDBY"));
                    }
                    @Override public void onError(String utteranceId) {
                        handler.post(() -> setStatus("LOCAL AI ONLINE • STANDBY"));
                    }
                });
                // Keep the voice at a natural conversational pace and pitch.
                // The previous low pitch/rate combination made the handset voice
                // sound unnaturally synthetic and slow.
                speech.setSpeechRate(0.94f);
                speech.setPitch(0.96f);
                // Prefer the highest-quality installed offline British English voice.
                // This avoids network-dependent speech delays while choosing the
                // best local voice exposed by the device's TTS engine.
                if (Build.VERSION.SDK_INT >= 21 && speech.getVoices() != null) {
                    android.speech.tts.Voice bestBritishVoice = null;
                    for (android.speech.tts.Voice voice : speech.getVoices()) {
                        if (voice.getLocale() != null
                                && "en".equalsIgnoreCase(voice.getLocale().getLanguage())
                                && "GB".equalsIgnoreCase(voice.getLocale().getCountry())
                                && !voice.isNetworkConnectionRequired()
                                && (bestBritishVoice == null
                                    || voice.getQuality() > bestBritishVoice.getQuality())) {
                            bestBritishVoice = voice;
                        }
                    }
                    if (bestBritishVoice != null) speech.setVoice(bestBritishVoice);
                }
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
        if (reactorAnimator != null) { reactorAnimator.cancel(); reactorAnimator = null; }
        if (speech != null) { speech.stop(); speech.shutdown(); speech = null; }
        if (brain != null) { brain.close(); brain = null; }
        super.onDestroy();
    }
}
