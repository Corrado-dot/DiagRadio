package com.webradio.diag;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.view.KeyEvent;

/**
 * Receiver statico per intercettare broadcast proprietari
 * delle autoradio cinesi anche quando l'activity non e in primo piano.
 */
public class KeyBroadcastReceiver extends BroadcastReceiver {

    private static final String TAG = "KeyBroadcastReceiver";

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        if (action == null) return;

        StringBuilder sb = new StringBuilder();
        sb.append("action=").append(action);

        // Logga tutti gli extras per identificare il formato
        Bundle extras = intent.getExtras();
        if (extras != null) {
            for (String key : extras.keySet()) {
                Object val = extras.get(key);
                sb.append(" | ").append(key).append("=").append(val);

                // Se e un KeyEvent, decodificalo
                if (val instanceof KeyEvent) {
                    KeyEvent ke = (KeyEvent) val;
                    sb.append(" [keyCode=").append(ke.getKeyCode())
                      .append(" name=").append(KeyEvent.keyCodeToString(ke.getKeyCode()))
                      .append("]");
                }
            }
        }

        // Controlla anche gli integer extras comuni
        int keyCode = intent.getIntExtra("keyCode", -1);
        if (keyCode == -1) keyCode = intent.getIntExtra("key", -1);
        if (keyCode == -1) keyCode = intent.getIntExtra("KeyCode", -1);
        if (keyCode == -1) keyCode = intent.getIntExtra("key_code", -1);
        if (keyCode == -1) keyCode = intent.getIntExtra("value", -1);
        if (keyCode != -1) {
            sb.append(" | DECODED_KEY=").append(keyCode)
              .append(" (").append(KeyEvent.keyCodeToString(keyCode)).append(")");
        }

        String msg = sb.toString();
        Log.d(TAG, msg);

        // Notifica l'activity se attiva
        DiagActivity.onStaticBroadcast(msg);
    }
}
