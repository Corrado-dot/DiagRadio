package com.webradio.diag;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.KeyEvent;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Set;

public class DiagActivity extends AppCompatActivity {

    private static final String TAG = "DiagVolante";
    private TextView logView;
    private TextView statusView;
    private TextView counterView;
    private ScrollView scrollView;
    private Handler handler;
    private SimpleDateFormat sdf;

    private int countMediaSession = 0;
    private int countKeyEvent = 0;
    private int countBroadcast = 0;
    private int countCanbus = 0;
    private int countOther = 0;

    private static DiagActivity instance;
    private BroadcastReceiver dynamicReceiver;

    public static DiagActivity getInstance() {
        return instance;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        instance = this;
        handler = new Handler(Looper.getMainLooper());
        sdf = new SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault());

        // UI costruita in codice (niente XML layout, piu leggero)
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF0A0A0C);
        root.setPadding(16, 16, 16, 16);

        // Titolo
        TextView title = new TextView(this);
        title.setText("DIAGNOSTICA COMANDI VOLANTE");
        title.setTextColor(0xFF7EC8E3);
        title.setTextSize(16);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, 0, 0, 12);
        root.addView(title);

        // Status
        statusView = new TextView(this);
        statusView.setTextColor(0xFF6A6A80);
        statusView.setTextSize(11);
        statusView.setPadding(8, 8, 8, 8);
        statusView.setBackgroundColor(0xFF111116);
        root.addView(statusView);

        // Contatori
        counterView = new TextView(this);
        counterView.setTextColor(0xFF3DD68C);
        counterView.setTextSize(13);
        counterView.setPadding(8, 12, 8, 12);
        counterView.setBackgroundColor(0xFF111116);
        root.addView(counterView);
        updateCounters();

        // Pulsanti
        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setPadding(0, 8, 0, 8);

        Button startBtn = new Button(this);
        startBtn.setText("AVVIA TEST");
        startBtn.setTextSize(12);
        startBtn.setBackgroundColor(0xFF1A3A5C);
        startBtn.setTextColor(0xFF7EC8E3);
        startBtn.setPadding(24, 12, 24, 12);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        bp.setMargins(0, 0, 4, 0);
        startBtn.setLayoutParams(bp);
        startBtn.setOnClickListener(v -> startTest());
        btnRow.addView(startBtn);

        Button clearBtn = new Button(this);
        clearBtn.setText("SVUOTA");
        clearBtn.setTextSize(12);
        clearBtn.setBackgroundColor(0xFF2A2A35);
        clearBtn.setTextColor(0xFF6A6A80);
        clearBtn.setPadding(24, 12, 24, 12);
        LinearLayout.LayoutParams bp2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        bp2.setMargins(4, 0, 0, 0);
        clearBtn.setLayoutParams(bp2);
        clearBtn.setOnClickListener(v -> clearLog());
        btnRow.addView(clearBtn);

        root.addView(btnRow);

        // Log scrollabile
        scrollView = new ScrollView(this);
        scrollView.setBackgroundColor(0xFF111116);
        scrollView.setPadding(8, 8, 8, 8);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1);
        scrollView.setLayoutParams(sp);

        logView = new TextView(this);
        logView.setTextColor(0xFFD8D8E8);
        logView.setTextSize(10);
        logView.setTypeface(android.graphics.Typeface.MONOSPACE);
        scrollView.addView(logView);

        root.addView(scrollView);

        // Info
        TextView info = new TextView(this);
        info.setText("Premi AVVIA, poi usa i tasti del volante.\nOgni evento intercettato appare nel log.");
        info.setTextColor(0xFF6A6A80);
        info.setTextSize(10);
        info.setPadding(0, 8, 0, 0);
        root.addView(info);

        setContentView(root);

        // Info sistema
        updateStatus();
        addLog("SISTEMA", "Android " + Build.VERSION.RELEASE + " (SDK " + Build.VERSION.SDK_INT + ")");
        addLog("SISTEMA", "Device: " + Build.MANUFACTURER + " " + Build.MODEL);
        addLog("SISTEMA", "Board: " + Build.BOARD + " | Hardware: " + Build.HARDWARE);
        addLog("SISTEMA", "Display: " + Build.DISPLAY);
        addLog("SISTEMA", "Product: " + Build.PRODUCT);

        // Registra receiver dinamico per intercettare TUTTI i broadcast
        registerDynamicReceiver();

        // Elenca i pacchetti installati che contengono "canbus", "mcu", "car"
        listCarPackages();
    }

    private void startTest() {
        addLog("START", "=== AVVIO TEST ===");

        // Avvia il servizio media
        Intent serviceIntent = new Intent(this, DiagMediaService.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(serviceIntent);
        } else {
            startService(serviceIntent);
        }
        DiagMediaService.setEventCallback(this::onMediaSessionEvent);

        addLog("START", "MediaBrowserService avviato");
        addLog("START", "MediaSession attiva con tutti gli handler");
        addLog("START", "BroadcastReceiver registrato");
        addLog("START", ">>> ORA PREMI I TASTI DEL VOLANTE <<<");

        // Richiedi audio focus
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        if (am != null) {
            addLog("AUDIO", "Audio focus richiesto");
        }
    }

    /**
     * Registra un BroadcastReceiver dinamico che intercetta
     * QUALSIASI broadcast che contiene "key", "canbus", "media", "mcu"
     * nel nome dell'action.
     */
    private void registerDynamicReceiver() {
        dynamicReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                String action = intent.getAction();
                if (action == null) return;

                StringBuilder sb = new StringBuilder();
                sb.append("action=").append(action);

                // Logga tutti gli extras
                Bundle extras = intent.getExtras();
                if (extras != null) {
                    for (String key : extras.keySet()) {
                        Object val = extras.get(key);
                        sb.append("\n  ").append(key).append("=").append(val);
                        if (val instanceof KeyEvent) {
                            KeyEvent ke = (KeyEvent) val;
                            sb.append("\n    keyCode=").append(ke.getKeyCode());
                            sb.append(" action=").append(ke.getAction());
                            sb.append(" name=").append(KeyEvent.keyCodeToString(ke.getKeyCode()));
                        }
                    }
                }

                countBroadcast++;
                if (action.toLowerCase().contains("canbus") ||
                    action.toLowerCase().contains("mcu") ||
                    action.toLowerCase().contains("car")) {
                    countCanbus++;
                    addLog("CANBUS", sb.toString());
                } else {
                    addLog("BROADCAST", sb.toString());
                }
                updateCounters();
            }
        };

        IntentFilter filter = new IntentFilter();
        // Standard
        filter.addAction("android.intent.action.MEDIA_BUTTON");
        // Autoradio cinesi - tutte le varianti conosciute
        String[] actions = {
            "com.canbus.key", "com.canbus.KEYEVENT",
            "com.Car.KEYEVENT", "com.car.canbus.keyevent",
            "android.car.intent.action.KEY_EVENT",
            "com.sztogether.carmachine.ACTION_SEND",
            "com.android.MTCnavi.MCU_KEY",
            "net.easyconn.action.KEY",
            "com.mtc.keyevent",
            "com.microntek.canbusdirect",
            "com.microntek.canbus.report",
            "com.joying.signal",
            "com.syu.canbus.key",
            "com.wits.pms.action.KEY_EVENT",
            "com.roadrover.services.keyevent",
            "com.hwanma.key",
            "com.xtrons.canbus.KEY",
            "com.ys.canbus.key",
            "com.zqc.canbus.key",
            "com.android.car.media.KEY",
            "com.topway.canbus.KEY_EVENT",
            "com.klyde.canbus.key",
            "com.asvp.canbus.key",
            "android.car.input.KEY_EVENT"
        };
        for (String a : actions) {
            filter.addAction(a);
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(dynamicReceiver, filter, Context.RECEIVER_EXPORTED);
        } else {
            registerReceiver(dynamicReceiver, filter);
        }

        addLog("SETUP", "Receiver dinamico registrato per " + (actions.length + 1) + " azioni");
    }

    /**
     * Cerca pacchetti installati relativi a canbus/mcu/car
     * per identificare il sistema proprietario dell'autoradio.
     */
    private void listCarPackages() {
        try {
            java.util.List<android.content.pm.PackageInfo> packages =
                getPackageManager().getInstalledPackages(0);
            int found = 0;
            for (android.content.pm.PackageInfo pi : packages) {
                String name = pi.packageName.toLowerCase();
                if (name.contains("canbus") || name.contains("mcu") ||
                    name.contains("carlauncher") || name.contains("carservice") ||
                    name.contains("microntek") || name.contains("mtcnavi") ||
                    name.contains("easyconn") || name.contains("joying") ||
                    name.contains("roadrover") || name.contains("topway") ||
                    name.contains("wits.pms") || name.contains("xtrons") ||
                    name.contains("sztogether") || name.contains("hwanma") ||
                    name.contains("klyde") || name.contains("syu.") ||
                    name.contains("car.media") || name.contains("car.input") ||
                    name.contains("canbox") || name.contains("autokit")) {
                    addLog("PACCHETTO", pi.packageName + " v" + pi.versionName);
                    found++;
                }
            }
            if (found == 0) {
                // Cerca piu ampio
                for (android.content.pm.PackageInfo pi : packages) {
                    String name = pi.packageName.toLowerCase();
                    if (name.contains("car") || name.contains("auto") ||
                        name.contains("radio") || name.contains("media")) {
                        addLog("PACCHETTO", pi.packageName);
                        found++;
                        if (found > 20) break; // limita output
                    }
                }
            }
            addLog("SISTEMA", found + " pacchetti auto/media trovati");
        } catch (Exception e) {
            addLog("ERRORE", "Lista pacchetti: " + e.getMessage());
        }
    }

    // ===== INTERCETTAZIONE KEYEVENT =====

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        logKeyEvent("KEY_DOWN", keyCode, event);
        return true; // Consuma TUTTI i tasti per diagnostica
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        logKeyEvent("KEY_UP", keyCode, event);
        return true;
    }

    @Override
    public boolean onKeyLongPress(int keyCode, KeyEvent event) {
        logKeyEvent("KEY_LONG", keyCode, event);
        return true;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        // Intercetta PRIMA del sistema
        String action = event.getAction() == KeyEvent.ACTION_DOWN ? "DISPATCH_DN" :
                        event.getAction() == KeyEvent.ACTION_UP ? "DISPATCH_UP" : "DISPATCH_?";
        logKeyEvent(action, event.getKeyCode(), event);
        return true; // Consuma tutto
    }

    private void logKeyEvent(String type, int keyCode, KeyEvent event) {
        String name = KeyEvent.keyCodeToString(keyCode);
        String detail = "code=" + keyCode + " name=" + name +
                       " scan=" + event.getScanCode() +
                       " device=" + event.getDeviceId() +
                       " source=0x" + Integer.toHexString(event.getSource());

        countKeyEvent++;
        addLog(type, detail);
        updateCounters();
    }

    // ===== CALLBACK DA MEDIA SESSION =====

    public void onMediaSessionEvent(String event) {
        countMediaSession++;
        addLog("MEDIA_SESS", event);
        updateCounters();
    }

    // ===== CALLBACK DA BROADCAST RECEIVER STATICO =====

    public static void onStaticBroadcast(String event) {
        DiagActivity act = getInstance();
        if (act != null) {
            act.countBroadcast++;
            act.addLog("STATIC_BC", event);
            act.updateCounters();
        }
    }

    // ===== UI HELPERS =====

    public void addLog(String tag, String message) {
        String ts = sdf.format(new Date());
        String line = ts + " [" + tag + "] " + message + "\n";
        Log.d(TAG, line);

        handler.post(() -> {
            logView.append(line);
            scrollView.post(() -> scrollView.fullScroll(View.FOCUS_DOWN));
        });
    }

    private void clearLog() {
        logView.setText("");
        countMediaSession = 0;
        countKeyEvent = 0;
        countBroadcast = 0;
        countCanbus = 0;
        countOther = 0;
        updateCounters();
    }

    private void updateCounters() {
        handler.post(() -> {
            counterView.setText(
                "MediaSession: " + countMediaSession +
                "  |  KeyEvent: " + countKeyEvent +
                "  |  Broadcast: " + countBroadcast +
                "  |  CanBus: " + countCanbus
            );
        });
    }

    private void updateStatus() {
        StringBuilder sb = new StringBuilder();
        sb.append("MediaSession API: ").append("SI").append("\n");
        sb.append("Android: ").append(Build.VERSION.RELEASE).append("\n");
        sb.append("Device: ").append(Build.MANUFACTURER).append(" ").append(Build.MODEL);
        statusView.setText(sb.toString());
    }

    @Override
    protected void onDestroy() {
        instance = null;
        if (dynamicReceiver != null) {
            try { unregisterReceiver(dynamicReceiver); } catch (Exception e) {}
        }
        super.onDestroy();
    }
}
