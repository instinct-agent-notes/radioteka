package com.radioteka.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.graphics.drawable.Icon;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.MediaPlayer;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.os.SystemClock;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

public class PlayerService extends Service
        implements MediaPlayer.OnPreparedListener, MediaPlayer.OnErrorListener, MediaPlayer.OnInfoListener {

    public static final String ACTION_PLAY = "com.radioteka.app.PLAY";
    public static final String ACTION_TOGGLE = "com.radioteka.app.TOGGLE";
    public static final String ACTION_CLOSE = "com.radioteka.app.CLOSE";
    public static final String ACTION_NEXT = "com.radioteka.app.NEXT";
    public static final String ACTION_PREV = "com.radioteka.app.PREV";
    public static final String BROADCAST_STATE = "com.radioteka.app.STATE";

    public static final int ST_IDLE = 0;
    public static final int ST_LOADING = 1;
    public static final int ST_PLAYING = 2;
    public static final int ST_PAUSED = 3;
    public static final int ST_ERROR = 4;

    // Snapshot of what is playing, readable by the UI when it is reopened from the
    // lock screen or the notification while the service is already running.
    public static volatile String snapUrl;
    public static volatile String snapName;
    public static volatile int snapState = ST_IDLE;

    private static final String CHANNEL_ID = "playback";
    private static final int NOTIF_ID = 1001;

    private MediaPlayer mp;
    private MediaSession session;
    private Bitmap art;
    private String curUrl;
    private String curName = "";
    private String curLogo;
    private String curCat = "music";
    private String curTrack;
    private String curResolve;
    private IcyMeta icy;
    private final android.os.Handler ui = new android.os.Handler(android.os.Looper.getMainLooper());
    private int state = ST_IDLE;
    private AudioManager am;
    private AudioFocusRequest focusRequest;
    private boolean ducking = false;
    private boolean pausedByFocus = false;
    private long pausedAt = 0;
    private BroadcastReceiver noisyReceiver;
    private NotificationManager nm;

    private final AudioManager.OnAudioFocusChangeListener focusListener =
            new AudioManager.OnAudioFocusChangeListener() {
                public void onAudioFocusChange(int change) {
                    if (change == AudioManager.AUDIOFOCUS_LOSS) {
                        closeAll();
                    } else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                        if (mp != null && mp.isPlaying()) {
                            mp.pause();
                            pausedByFocus = true;
                            setState(ST_PAUSED);
                        }
                    } else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
                        if (mp != null) { mp.setVolume(0.2f, 0.2f); ducking = true; }
                    } else if (change == AudioManager.AUDIOFOCUS_GAIN) {
                        if (mp != null && ducking) { mp.setVolume(1f, 1f); ducking = false; }
                        if (mp != null && pausedByFocus) {
                            pausedByFocus = false;
                            mp.start();
                            setState(ST_PLAYING);
                        }
                    }
                }
            };

    @Override
    public void onCreate() {
        super.onCreate();
        am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL_ID, "التشغيل", NotificationManager.IMPORTANCE_LOW);
            ch.setDescription("تشغيل الراديو في الخلفية");
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
        setupSession();
    }

    /**
     * A real MediaSession is what makes the app look like a music app to Android:
     * lock screen card, notification shade player, the media tile in quick settings,
     * Bluetooth / headset buttons and the media output picker all talk to this.
     */
    private void setupSession() {
        session = new MediaSession(this, "Radioteka");
        session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS
                | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent openPi = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        session.setSessionActivity(openPi);
        session.setCallback(new MediaSession.Callback() {
            @Override
            public void onPlay() {
                resume();
            }

            @Override
            public void onPause() {
                pause();
            }

            @Override
            public void onStop() {
                closeAll();
            }

            @Override
            public void onSkipToNext() {
                skip(1);
            }

            @Override
            public void onSkipToPrevious() {
                skip(-1);
            }
        });
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : null;
        if (ACTION_PLAY.equals(action)) {
            String url = intent.getStringExtra("url");
            if (url != null && url.equals(curUrl) && mp != null) {
                toggle();
            } else if (url != null) {
                curUrl = url;
                curName = intent.getStringExtra("name");
                curLogo = intent.getStringExtra("logo");
                String cat = intent.getStringExtra("cat");
                curCat = cat != null ? cat : "music";
                curResolve = intent.getStringExtra("resolve");
                loadArt();
                startForegroundNow();
                startStream();
            }
        } else if (ACTION_NEXT.equals(action)) {
            skip(1);
        } else if (ACTION_PREV.equals(action)) {
            skip(-1);
        } else if (ACTION_TOGGLE.equals(action)) {
            toggle();
        } else if (ACTION_CLOSE.equals(action)) {
            closeAll();
        }
        return START_NOT_STICKY;
    }

    private void startForegroundNow() {
        setState(ST_LOADING);
    }

    private void startStream() {
        releasePlayer();
        String src = resolveStream(curUrl, curResolve);
        try {
            mp = new MediaPlayer();
            mp.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build());
            mp.setWakeMode(getApplicationContext(), PowerManager.PARTIAL_WAKE_LOCK);
            mp.setOnPreparedListener(this);
            mp.setOnErrorListener(this);
            mp.setOnInfoListener(this);
            mp.setDataSource(src);
            setState(ST_LOADING);
            mp.prepareAsync();
        } catch (Exception e) {
            broadcastError("مشكلة في فتح البث");
            closeAll();
        }
    }

    /**
     * Previous / next move through the full station list in the order it is
     * shipped, and wrap around at both ends. The player bar and the lock screen
     * buttons both land here, so they always agree.
     */
    /**
     * نجوم إف إم only publishes a signed, hour-long URL on its own site, so the
     * app asks the station's own endpoint for a fresh one each time it tunes in
     * and falls back to the stored stream if that call fails for any reason.
     */
    private String resolveStream(String url, String resolveUrl) {
        if (resolveUrl == null || resolveUrl.length() == 0) return url;
        HttpURLConnection c = null;
        InputStream in = null;
        try {
            c = (HttpURLConnection) new URL(resolveUrl).openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(8000);
            c.setRequestProperty("User-Agent", "Radioteka/1.7");
            in = c.getInputStream();
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] tmp = new byte[4096];
            int n;
            while ((n = in.read(tmp)) > 0 && buf.size() < 65536) buf.write(tmp, 0, n);
            JSONObject o = new JSONObject(new String(buf.toByteArray(), "UTF-8"));
            String audio = o.optString("audio", null);
            if (audio != null && audio.startsWith("http")) return audio;
        } catch (Exception ignored) {
        } finally {
            try { if (in != null) in.close(); } catch (Exception ignored) {}
            if (c != null) {
                try { c.disconnect(); } catch (Exception ignored) {}
            }
        }
        return url;
    }

    private void skip(int dir) {
        java.util.List<Station> list = Stations.load(this);
        if (list.isEmpty()) return;
        int at = -1;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).url.equals(curUrl)) { at = i; break; }
        }
        int n = list.size();
        int next = at < 0 ? 0 : (((at + dir) % n) + n) % n;
        Station s = list.get(next);
        curUrl = s.url;
        curName = s.name;
        curLogo = s.logo;
        curCat = s.category;
        curResolve = s.resolve;
        loadArt();
        startForegroundNow();
        startStream();
    }

    /** Title of the track the station is playing right now, when it tells us. */
    private void startMeta() {
        stopMeta();
        if (curUrl == null) return;
        icy = new IcyMeta(curUrl, curName, new IcyMeta.Listener() {
            public void onTitle(final String title) {
                ui.post(new Runnable() {
                    public void run() {
                        if (state == ST_IDLE) return;
                        curTrack = title;
                        updateSession();
                        updateNotification();
                        broadcastState();
                    }
                });
            }
        });
        Thread t = new Thread(icy, "icy-meta");
        t.setDaemon(true);
        t.start();
    }

    private void stopMeta() {
        if (icy != null) {
            icy.stop();
            icy = null;
        }
        curTrack = null;
    }

    private void toggle() {
        if (state == ST_PLAYING) {
            pause();
        } else if (state == ST_PAUSED) {
            resume();
        }
    }

    private void pause() {
        if (mp != null && state == ST_PLAYING) {
            try { mp.pause(); } catch (Exception ignored) {}
            stopMeta();
            setState(ST_PAUSED);
        }
    }

    private void resume() {
        if (mp == null) return;
        if (state != ST_PAUSED) return;
        // Live radio: after a real pause the buffered audio is stale (and the
        // server may have dropped the connection), so reconnect to the live edge
        // instead of replaying from where we stopped.
        if (pausedAt > 0 && SystemClock.elapsedRealtime() - pausedAt > 8000) {
            startStream();
            return;
        }
        if (!requestFocus()) return;
        try { mp.start(); } catch (Exception ignored) {}
        setState(ST_PLAYING);
        startMeta();
    }

    private boolean requestFocus() {
        int res;
        if (Build.VERSION.SDK_INT >= 26) {
            focusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setOnAudioFocusChangeListener(focusListener)
                    .build();
            res = am.requestAudioFocus(focusRequest);
        } else {
            res = am.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
        }
        return res == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
    }

    private void abandonFocus() {
        if (Build.VERSION.SDK_INT >= 26 && focusRequest != null) {
            am.abandonAudioFocusRequest(focusRequest);
        } else {
            am.abandonAudioFocus(focusListener);
        }
    }

    @Override
    public void onPrepared(MediaPlayer player) {
        if (!requestFocus()) {
            broadcastError("مشغول بمكالمة أو تطبيق تاني");
            closeAll();
            return;
        }
        registerNoisy();
        player.start();
        setState(ST_PLAYING);
        startMeta();
    }

    @Override
    public boolean onError(MediaPlayer player, int what, int extra) {
        broadcastError("المحطة مش شغالة دلوقتي، جرب تاني");
        closeAll();
        return true;
    }

    @Override
    public boolean onInfo(MediaPlayer player, int what, int extra) {
        if (what == MediaPlayer.MEDIA_INFO_BUFFERING_START && state == ST_PLAYING) {
            setState(ST_LOADING);
        } else if (what == MediaPlayer.MEDIA_INFO_BUFFERING_END && state == ST_LOADING && mp != null) {
            setState(mp.isPlaying() ? ST_PLAYING : ST_PAUSED);
        }
        return false;
    }

    private void registerNoisy() {
        if (noisyReceiver != null) return;
        noisyReceiver = new BroadcastReceiver() {
            public void onReceive(Context c, Intent i) {
                if (mp != null && mp.isPlaying()) {
                    mp.pause();
                    setState(ST_PAUSED);
                }
            }
        };
        IntentFilter f = new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(noisyReceiver, f, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(noisyReceiver, f);
        }
    }

    private void unregisterNoisy() {
        if (noisyReceiver != null) {
            try { unregisterReceiver(noisyReceiver); } catch (Exception ignored) {}
            noisyReceiver = null;
        }
    }

    private void loadArt() {
        art = null;
        if (curUrl == null) return;
        Station s = null;
        try {
            for (Station x : Stations.load(this)) {
                if (x.url.equals(curUrl)) { s = x; break; }
            }
        } catch (Exception ignored) {}
        if (s == null) {
            s = new Station();
            s.id = curUrl;
            s.name = curName;
            s.category = curCat;
            s.url = curUrl;
            s.logo = curLogo;
        }
        try {
            Typeface bold = Typeface.createFromAsset(getAssets(), "fonts/tajawal_bold.ttf");
            art = LogoLoader.get(this, s, bold);
        } catch (Exception ignored) {}
    }

    private void setState(int s) {
        state = s;
        if (s == ST_PAUSED) {
            if (pausedAt == 0) pausedAt = SystemClock.elapsedRealtime();
        } else {
            pausedAt = 0;
        }
        snapState = s;
        snapUrl = s == ST_IDLE ? null : curUrl;
        snapName = s == ST_IDLE ? null : curName;
        updateSession();
        updateNotification();
        broadcastState();
    }

    private void updateSession() {
        if (session == null) return;
        int pb;
        float speed;
        if (state == ST_LOADING) {
            pb = PlaybackState.STATE_BUFFERING;
            speed = 1f;
        } else if (state == ST_PLAYING) {
            pb = PlaybackState.STATE_PLAYING;
            speed = 1f;
        } else if (state == ST_PAUSED) {
            pb = PlaybackState.STATE_PAUSED;
            speed = 0f;
        } else if (state == ST_ERROR) {
            pb = PlaybackState.STATE_ERROR;
            speed = 0f;
        } else {
            pb = PlaybackState.STATE_STOPPED;
            speed = 0f;
        }
        PlaybackState st = new PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PLAY
                        | PlaybackState.ACTION_PAUSE
                        | PlaybackState.ACTION_PLAY_PAUSE
                        | PlaybackState.ACTION_STOP
                        | PlaybackState.ACTION_SKIP_TO_NEXT
                        | PlaybackState.ACTION_SKIP_TO_PREVIOUS)
                .setState(pb, PlaybackState.PLAYBACK_POSITION_UNKNOWN, speed)
                .build();
        session.setPlaybackState(st);

        String title = curTrack != null && curTrack.length() > 0
                ? curTrack : (curName != null ? curName : "Radioteka");
        MediaMetadata.Builder md = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, curName != null ? curName : "راديوتيكا · بث مباشر")
                .putString(MediaMetadata.METADATA_KEY_ALBUM, "Radioteka");
        if (art != null) {
            md.putBitmap(MediaMetadata.METADATA_KEY_ART, art);
            md.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, art);
        }
        session.setMetadata(md.build());

        boolean live = state == ST_LOADING || state == ST_PLAYING || state == ST_PAUSED;
        session.setActive(live);
    }

    private void broadcastState() {
        Intent i = new Intent(BROADCAST_STATE);
        i.setPackage(getPackageName());
        i.putExtra("url", curUrl);
        i.putExtra("state", state);
        i.putExtra("name", curName);
        i.putExtra("title", curTrack);
        sendBroadcast(i);
    }

    private void broadcastError(String msg) {
        Intent i = new Intent(BROADCAST_STATE);
        i.setPackage(getPackageName());
        i.putExtra("url", curUrl);
        i.putExtra("state", ST_ERROR);
        i.putExtra("error", msg);
        sendBroadcast(i);
    }

    private void updateNotification() {
        if (state == ST_IDLE) return;
        Notification n = buildNotification();
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            } else {
                startForeground(NOTIF_ID, n);
            }
        } catch (Exception e) {
            nm.notify(NOTIF_ID, n);
        }
    }

    private Notification buildNotification() {
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent openPi = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        Intent toggle = new Intent(this, PlayerService.class).setAction(ACTION_TOGGLE);
        PendingIntent togglePi = PendingIntent.getService(this, 1, toggle,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        Intent prev = new Intent(this, PlayerService.class).setAction(ACTION_PREV);
        PendingIntent prevPi = PendingIntent.getService(this, 3, prev,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        Intent next = new Intent(this, PlayerService.class).setAction(ACTION_NEXT);
        PendingIntent nextPi = PendingIntent.getService(this, 4, next,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        Intent close = new Intent(this, PlayerService.class).setAction(ACTION_CLOSE);
        PendingIntent closePi = PendingIntent.getService(this, 2, close,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        String text;
        boolean playing = state == ST_PLAYING;
        if (state == ST_LOADING) text = "جارٍ التحميل…";
        else if (playing && curTrack != null && curTrack.length() > 0) text = curTrack;
        else if (playing) text = "بث مباشر";
        else text = "متوقف مؤقتًا";

        Notification.Builder b = new Notification.Builder(this, CHANNEL_ID);
        b.setSmallIcon(R.drawable.ic_radio)
                .setContentTitle(curName)
                .setContentText(text)
                .setContentIntent(openPi)
                .setCategory(Notification.CATEGORY_TRANSPORT)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setShowWhen(false)
                .setColor(0xFFE94560)
                .setOnlyAlertOnce(true)
                .setOngoing(playing || state == ST_LOADING)
                .setDeleteIntent(closePi);

        b.addAction(new Notification.Action.Builder(
                Icon.createWithResource(this, R.drawable.ic_prev), "السابق", prevPi).build());
        if (state != ST_LOADING) {
            b.addAction(new Notification.Action.Builder(
                    Icon.createWithResource(this, playing ? R.drawable.ic_pause : R.drawable.ic_play),
                    playing ? "إيقاف مؤقت" : "تشغيل", togglePi).build());
        }
        b.addAction(new Notification.Action.Builder(
                Icon.createWithResource(this, R.drawable.ic_next), "التالي", nextPi).build());
        b.addAction(new Notification.Action.Builder(
                Icon.createWithResource(this, R.drawable.ic_close), "إغلاق", closePi).build());

        Notification.MediaStyle style = new Notification.MediaStyle();
        if (session != null) style.setMediaSession(session.getSessionToken());
        style.setShowActionsInCompactView(0, 1, 2);
        b.setStyle(style);

        if (art != null) b.setLargeIcon(art);
        return b.build();
    }

    private void releasePlayer() {
        stopMeta();
        if (mp != null) {
            try { mp.reset(); mp.release(); } catch (Exception ignored) {}
            mp = null;
        }
    }

    private void closeAll() {
        unregisterNoisy();
        releasePlayer();
        abandonFocus();
        state = ST_IDLE;
        snapState = ST_IDLE;
        snapUrl = null;
        snapName = null;
        if (session != null) {
            session.setActive(false);
            session.setPlaybackState(new PlaybackState.Builder()
                    .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE
                            | PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_STOP)
                    .setState(PlaybackState.STATE_STOPPED, PlaybackState.PLAYBACK_POSITION_UNKNOWN, 0f)
                    .build());
        }
        broadcastState();
        stopForeground(true);
        stopSelf();
    }

    @Override
    public void onDestroy() {
        unregisterNoisy();
        releasePlayer();
        if (session != null) {
            session.setActive(false);
            session.release();
            session = null;
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
