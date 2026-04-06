package com.webradio.diag;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.Bundle;
import android.support.v4.media.MediaBrowserCompat;
import android.support.v4.media.MediaMetadataCompat;
import android.support.v4.media.session.MediaSessionCompat;
import android.support.v4.media.session.PlaybackStateCompat;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.media.MediaBrowserServiceCompat;
import androidx.media.session.MediaButtonReceiver;

import java.util.ArrayList;
import java.util.List;

public class DiagMediaService extends MediaBrowserServiceCompat {

    private static final String TAG = "DiagMediaService";
    private static final String CHANNEL_ID = "diag_channel";
    private static final int NOTIFICATION_ID = 1;

    private MediaSessionCompat mediaSession;
    private MediaPlayer silentPlayer;

    public interface EventCallback {
        void onEvent(String description);
    }

    private static EventCallback eventCallback;

    public static void setEventCallback(EventCallback cb) {
        eventCallback = cb;
    }

    private void reportEvent(String event) {
        Log.d(TAG, "EVENT: " + event);
        if (eventCallback != null) {
            eventCallback.onEvent(event);
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        createNotificationChannel();
        setupMediaSession();
        startSilentAudio();
        requestAudioFocus();
        showNotification();
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(
                CHANNEL_ID, "Diag Volante", NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) nm.createNotificationChannel(ch);
        }
    }

    private void setupMediaSession() {
        mediaSession = new MediaSessionCompat(this, TAG);

        mediaSession.setFlags(
            MediaSessionCompat.FLAG_HANDLES_MEDIA_BUTTONS |
            MediaSessionCompat.FLAG_HANDLES_TRANSPORT_CONTROLS
        );

        mediaSession.setCallback(new MediaSessionCompat.Callback() {
            @Override
            public void onPlay() {
                reportEvent("PLAY");
            }

            @Override
            public void onPause() {
                reportEvent("PAUSE");
            }

            @Override
            public void onStop() {
                reportEvent("STOP");
            }

            @Override
            public void onSkipToNext() {
                reportEvent("SKIP_NEXT");
            }

            @Override
            public void onSkipToPrevious() {
                reportEvent("SKIP_PREVIOUS");
            }

            @Override
            public void onFastForward() {
                reportEvent("FAST_FORWARD");
            }

            @Override
            public void onRewind() {
                reportEvent("REWIND");
            }

            @Override
            public void onSeekTo(long pos) {
                reportEvent("SEEK_TO pos=" + pos);
            }

            @Override
            public void onCustomAction(String action, Bundle extras) {
                reportEvent("CUSTOM action=" + action);
            }

            @Override
            public boolean onMediaButtonEvent(@NonNull Intent mediaButtonIntent) {
                String action = mediaButtonIntent.getAction();
                android.view.KeyEvent ke = mediaButtonIntent.getParcelableExtra(Intent.EXTRA_KEY_EVENT);
                if (ke != null) {
                    reportEvent("MEDIA_BUTTON keyCode=" + ke.getKeyCode() +
                               " name=" + android.view.KeyEvent.keyCodeToString(ke.getKeyCode()) +
                               " action=" + (ke.getAction() == android.view.KeyEvent.ACTION_DOWN ? "DOWN" : "UP"));
                } else {
                    reportEvent("MEDIA_BUTTON (no KeyEvent) action=" + action);
                }
                return super.onMediaButtonEvent(mediaButtonIntent);
            }
        });

        // Stato: playing con tutte le azioni abilitate
        long actions = PlaybackStateCompat.ACTION_PLAY
                     | PlaybackStateCompat.ACTION_PAUSE
                     | PlaybackStateCompat.ACTION_PLAY_PAUSE
                     | PlaybackStateCompat.ACTION_SKIP_TO_NEXT
                     | PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS
                     | PlaybackStateCompat.ACTION_FAST_FORWARD
                     | PlaybackStateCompat.ACTION_REWIND
                     | PlaybackStateCompat.ACTION_STOP
                     | PlaybackStateCompat.ACTION_SEEK_TO;

        mediaSession.setPlaybackState(new PlaybackStateCompat.Builder()
            .setActions(actions)
            .setState(PlaybackStateCompat.STATE_PLAYING, 0, 1.0f)
            .build());

        mediaSession.setMetadata(new MediaMetadataCompat.Builder()
            .putString(MediaMetadataCompat.METADATA_KEY_TITLE, "Test Volante")
            .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, "Diagnostica")
            .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, "Diag Radio")
            .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, -1)
            .build());

        mediaSession.setActive(true);
        setSessionToken(mediaSession.getSessionToken());

        reportEvent("MediaSession ATTIVA - tutti gli handler registrati");
    }

    /**
     * Riproduce silenzio per "ingannare" Android e fargli credere
     * che questa app sta effettivamente riproducendo audio.
     * Necessario perche Android 12 richiede audio attivo per
     * considerare la MediaSession come quella attiva.
     */
    private void startSilentAudio() {
        try {
            silentPlayer = new MediaPlayer();
            // Genera un "audio" vuoto usando un file temporaneo
            // Alternativa: usa setDataSource con un URL di silenzio
            // Per ora usiamo il tono del sistema a volume 0
            silentPlayer.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build());
            silentPlayer.setVolume(0f, 0f);

            // Crea un file WAV silenzioso in memoria
            java.io.File silentFile = createSilentWavFile();
            if (silentFile != null) {
                silentPlayer.setDataSource(silentFile.getAbsolutePath());
                silentPlayer.setLooping(true);
                silentPlayer.prepare();
                silentPlayer.start();
                reportEvent("Audio silenzioso avviato (MediaPlayer attivo)");
            } else {
                reportEvent("ATTENZIONE: impossibile creare audio silenzioso");
            }
        } catch (Exception e) {
            reportEvent("Errore audio silenzioso: " + e.getMessage());
        }
    }

    private java.io.File createSilentWavFile() {
        try {
            java.io.File file = new java.io.File(getCacheDir(), "silence.wav");
            int sampleRate = 8000;
            int numSamples = sampleRate; // 1 secondo
            int dataSize = numSamples * 2; // 16-bit mono

            byte[] wav = new byte[44 + dataSize];
            // RIFF header
            wav[0]='R'; wav[1]='I'; wav[2]='F'; wav[3]='F';
            int fileSize = 36 + dataSize;
            wav[4]=(byte)(fileSize&0xff); wav[5]=(byte)((fileSize>>8)&0xff);
            wav[6]=(byte)((fileSize>>16)&0xff); wav[7]=(byte)((fileSize>>24)&0xff);
            wav[8]='W'; wav[9]='A'; wav[10]='V'; wav[11]='E';
            // fmt
            wav[12]='f'; wav[13]='m'; wav[14]='t'; wav[15]=' ';
            wav[16]=16; wav[20]=1; // PCM
            wav[22]=1; // mono
            wav[24]=(byte)(sampleRate&0xff); wav[25]=(byte)((sampleRate>>8)&0xff);
            int byteRate = sampleRate * 2;
            wav[28]=(byte)(byteRate&0xff); wav[29]=(byte)((byteRate>>8)&0xff);
            wav[32]=2; // block align
            wav[34]=16; // bits per sample
            // data
            wav[36]='d'; wav[37]='a'; wav[38]='t'; wav[39]='a';
            wav[40]=(byte)(dataSize&0xff); wav[41]=(byte)((dataSize>>8)&0xff);
            wav[42]=(byte)((dataSize>>16)&0xff); wav[43]=(byte)((dataSize>>24)&0xff);
            // rest is silence (zeros)

            java.io.FileOutputStream fos = new java.io.FileOutputStream(file);
            fos.write(wav);
            fos.close();
            return file;
        } catch (Exception e) {
            return null;
        }
    }

    private void requestAudioFocus() {
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        if (am == null) return;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            AudioFocusRequest req = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build())
                .setOnAudioFocusChangeListener(focus ->
                    reportEvent("AudioFocus cambiato: " + focus))
                .build();
            int result = am.requestAudioFocus(req);
            reportEvent("AudioFocus richiesto, risultato: " + result +
                        (result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED ? " (OK)" : " (NEGATO)"));
        }
    }

    private void showNotification() {
        Intent contentIntent = new Intent(this, DiagActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 0, contentIntent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification n = new NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Test Volante")
            .setContentText("In ascolto comandi...")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentIntent(pi)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .addAction(android.R.drawable.ic_media_previous, "Prev",
                MediaButtonReceiver.buildMediaButtonPendingIntent(this,
                    PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS))
            .addAction(android.R.drawable.ic_media_pause, "Pause",
                MediaButtonReceiver.buildMediaButtonPendingIntent(this,
                    PlaybackStateCompat.ACTION_PAUSE))
            .addAction(android.R.drawable.ic_media_next, "Next",
                MediaButtonReceiver.buildMediaButtonPendingIntent(this,
                    PlaybackStateCompat.ACTION_SKIP_TO_NEXT))
            .setStyle(new androidx.media.app.NotificationCompat.MediaStyle()
                .setMediaSession(mediaSession.getSessionToken())
                .setShowActionsInCompactView(0, 1, 2))
            .build();

        startForeground(NOTIFICATION_ID, n);
    }

    @Nullable
    @Override
    public BrowserRoot onGetRoot(@NonNull String pkg, int uid, @Nullable Bundle hints) {
        return new BrowserRoot("root", null);
    }

    @Override
    public void onLoadChildren(@NonNull String parentId,
                               @NonNull Result<List<MediaBrowserCompat.MediaItem>> result) {
        result.sendResult(new ArrayList<>());
    }

    @Override
    public void onDestroy() {
        if (silentPlayer != null) {
            try { silentPlayer.stop(); silentPlayer.release(); } catch (Exception e) {}
        }
        if (mediaSession != null) {
            mediaSession.setActive(false);
            mediaSession.release();
        }
        super.onDestroy();
    }
}
