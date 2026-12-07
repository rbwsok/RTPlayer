package su.rbws.rtplayer.service;

import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.Context;
import android.content.BroadcastReceiver;
import android.os.Handler;
import android.net.Uri;
import androidx.core.content.ContextCompat;
import androidx.core.content.IntentCompat;
import androidx.core.app.NotificationCompat;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Binder;
import android.os.IBinder;
import android.support.v4.media.MediaMetadataCompat;
import android.support.v4.media.session.MediaSessionCompat;
import android.support.v4.media.session.PlaybackStateCompat;
import android.view.KeyEvent;

import androidx.media3.common.Player;

import java.util.concurrent.Future;
import java.util.function.Supplier;
import androidx.media.session.MediaButtonReceiver;

import su.rbws.rtplayer.FileUtils;
import su.rbws.rtplayer.MainActivity;
import su.rbws.rtplayer.R;
import su.rbws.rtplayer.RTApplication;
import su.rbws.rtplayer.service.soundplayer.SoundPlayer;

import static su.rbws.rtplayer.service.soundplayer.SoundPlayer.SoundPlayerCommand.*;

public class RTMediaService extends Service {
    private static final String CHANNEL = "playback";
    private static final int NOTIFICATION_ID = 1;
    private static final long ACTIONS = PlaybackStateCompat.ACTION_PLAY
            | PlaybackStateCompat.ACTION_PAUSE | PlaybackStateCompat.ACTION_PLAY_PAUSE
            | PlaybackStateCompat.ACTION_STOP | PlaybackStateCompat.ACTION_SEEK_TO
            | PlaybackStateCompat.ACTION_SKIP_TO_NEXT | PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS;

    private enum Focus { NONE, WAITING, HELD, INTERRUPTED }

    public final MediaButtonsMapper mediaButtonsMapper = new MediaButtonsMapper();
    private final IBinder binder = new MediaServiceBinder();
    private MediaSessionCompat session;
    private AudioManager audioManager;
    private AudioFocusRequest focusRequest;
    private SoundPlayer player;
    private SharedPreferences savedPlayback;
    private PendingIntent openPlayer;
    private Focus focus = Focus.NONE;
    private Runnable pendingPlayback;
    private boolean foreground;
    private boolean started;
    private boolean muted;
    private int duckPercent = 100;
    private long volume = 100;
    private String preparedTrack = "";
    private boolean trackReady;
    private Future<?> adjacentRequest;
    private int adjacentGeneration;
    private final Handler main = new Handler(android.os.Looper.getMainLooper());
    private final Runnable positionCheckpoint = new Runnable() {
        @Override public void run() {
            savePosition();
            main.postDelayed(this, 10000);
        }
    };

    private final BroadcastReceiver mediaReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            Uri volume = intent.getData();
            if (volume != null && FileUtils.isInsideDirectory(volume.getPath(), getCurrentTrack())) {
                pausePlayback();
                preparedTrack = "";
                trackReady = false;
                player.sendCommand(spcStop);
            }
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        audioManager = getSystemService(AudioManager.class);
        focusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAcceptsDelayedFocusGain(true)
                .setWillPauseWhenDucked(true)
                .setOnAudioFocusChangeListener(this::onFocusChanged)
                .build();

        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel(CHANNEL, getString(R.string.app_name),
                        NotificationManager.IMPORTANCE_LOW));
        openPlayer = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        session = new MediaSessionCompat(this, "RTPlayer");
        session.setSessionActivity(openPlayer);
        session.setCallback(callback);
        player = new SoundPlayer(this);
        savedPlayback = getSharedPreferences("playback", MODE_PRIVATE);
        publishState(PlaybackStateCompat.STATE_STOPPED, null);
        IntentFilter volumes = new IntentFilter(Intent.ACTION_MEDIA_EJECT);
        volumes.addAction(Intent.ACTION_MEDIA_UNMOUNTED);
        volumes.addAction(Intent.ACTION_MEDIA_REMOVED);
        volumes.addAction(Intent.ACTION_MEDIA_BAD_REMOVAL);
        volumes.addDataScheme("file");
        ContextCompat.registerReceiver(this, mediaReceiver, volumes, ContextCompat.RECEIVER_EXPORTED);
    }

    @Override
    public IBinder onBind(Intent intent) {
        return binder;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        started = true;
        if (intent != null && Intent.ACTION_MEDIA_BUTTON.equals(intent.getAction())) {
            if (!foreground)
                promote();
            MediaButtonReceiver.handleIntent(session, intent);
            // The session queues its command on the main looper.
            main.postDelayed(() -> {
                if (focus == Focus.NONE)
                    leaveForeground();
            }, 500);
        } else if (!foreground) {
            started = false;
            stopSelf(startId);
        }
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        cancelNavigation();
        unregisterReceiver(mediaReceiver);
        main.removeCallbacksAndMessages(null);
        savePosition();
        relinquishFocus();
        player.release();
        session.release();
        super.onDestroy();
    }

    public String getCurrentTrack() {
        return player.getCurrentTrack();
    }

    public void playSelection(String track) {
        if (!RTApplication.getSoundSourceManager().isFile(track))
            player.setRadioQueue(RTApplication.getSoundSourceManager().getViewableList());
        play(track);
    }

    private void play(String track) {
        cancelNavigation();
        if (track == null || track.isEmpty())
            return;
        withFocus(() -> {
            if (track.equals(preparedTrack) && (!RTApplication.getSoundSourceManager().isFile(track)
                    || FileUtils.fileExists(track))) {
                player.sendCommand(spcResume);
                return;
            }
            savePosition();
            preparedTrack = track;
            trackReady = false;
            player.sendCommand(spcPlay, track);
            if (track.equals(preparedTrack) && track.equals(savedPlayback.getString("track", ""))
                    && RTApplication.getSoundSourceManager().isFile(track)) {
                player.sendCommand(spcSetPosition, savedPlayback.getLong("position", 0));
            }
        });
    }

    private void toggleTrack(boolean next) {
        cancelNavigation();
        String current = getCurrentTrack();
        if (current.isEmpty())
            return;
        if (!RTApplication.getSoundSourceManager().isFile(current)) {
            playAdjacent(player.getAdjacentStation(next));
            return;
        }
        Supplier<String> lookup = player.fileNavigation(next);
        int generation = adjacentGeneration;
        adjacentRequest = RTApplication.getSoundSourceManager().fileRequests.submit(() -> {
            try {
                String track = lookup.get();
                main.post(() -> {
                    if (generation == adjacentGeneration) {
                        adjacentRequest = null;
                        playAdjacent(track);
                    }
                });
            } catch (RuntimeException error) {
                main.post(() -> {
                    if (generation == adjacentGeneration)
                        onPlaybackError(error);
                });
            }
        });
    }

    private void playAdjacent(String track) {
        if (track.isEmpty()) {
            stopPlayback();
            return;
        }
        withFocus(() -> {
            savePosition();
            preparedTrack = track;
            trackReady = false;
            player.sendCommand(spcPlay, track);
        });
    }

    private void cancelNavigation() {
        adjacentGeneration++;
        if (adjacentRequest != null) {
            adjacentRequest.cancel(true);
            adjacentRequest = null;
        }
    }

    public void mediaServiceNext() {
        if (focus == Focus.HELD)
            toggleTrack(true);
    }

    private void withFocus(Runnable command) {
        if (!foreground) {
            try {
                if (!started) {
                    startService(new Intent(this, RTMediaService.class));
                    started = true;
                }
                promote();
            } catch (IllegalStateException | SecurityException exception) {
                onPlaybackError(exception);
                return;
            }
        }

        session.setActive(true);
        if (focus == Focus.HELD) {
            command.run();
            return;
        }
        pendingPlayback = command;
        if (focus == Focus.WAITING || focus == Focus.INTERRUPTED)
            return;

        int result = audioManager.requestAudioFocus(focusRequest);
        if (result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            focus = Focus.WAITING;
            onFocusChanged(AudioManager.AUDIOFOCUS_GAIN);
        } else if (result == AudioManager.AUDIOFOCUS_REQUEST_DELAYED) {
            focus = Focus.WAITING;
            publishState(PlaybackStateCompat.STATE_BUFFERING, null);
        } else {
            pendingPlayback = null;
            leaveForeground();
            publishState(PlaybackStateCompat.STATE_PAUSED, getString(R.string.audio_focus_unavailable));
        }
    }

    private void onFocusChanged(int change) {
        if (focus == Focus.NONE)
            return;
        switch (change) {
            case AudioManager.AUDIOFOCUS_GAIN:
                focus = Focus.HELD;
                duckPercent = 100;
                applyVolume();
                Runnable command = pendingPlayback;
                pendingPlayback = null;
                if (command != null)
                    command.run();
                break;
            case AudioManager.AUDIOFOCUS_LOSS:
                pausePlayback();
                break;
            case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT:
                interruptPlayback();
                break;
            case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK:
                int action = RTApplication.getPreferencesData().getInterruptAction();
                if (action == 0) {
                    interruptPlayback();
                } else if (action >= 1 && action <= 3) {
                    duckPercent = 10 + action * 20;
                    applyVolume();
                }
                break;
            default:
                break;
        }
    }

    private void interruptPlayback() {
        if (focus != Focus.HELD)
            return;
        focus = Focus.INTERRUPTED;
        pendingPlayback = () -> player.sendCommand(spcResume);
        player.sendCommand(spcPause);
        publishState(PlaybackStateCompat.STATE_BUFFERING, null);
    }

    private void relinquishFocus() {
        pendingPlayback = null;
        Focus previous = focus;
        focus = Focus.NONE;
        if (previous != Focus.NONE)
            audioManager.abandonAudioFocusRequest(focusRequest);
        duckPercent = 100;
        applyVolume();
    }

    private void pausePlayback() {
        cancelNavigation();
        main.removeCallbacks(positionCheckpoint);
        savePosition();
        relinquishFocus();
        player.sendCommand(spcPause);
        leaveForeground();
        publishState(PlaybackStateCompat.STATE_PAUSED, null);
    }

    public void stopPlayback() {
        cancelNavigation();
        main.removeCallbacks(positionCheckpoint);
        savePosition();
        relinquishFocus();
        preparedTrack = "";
        trackReady = false;
        player.sendCommand(spcStop);
        leaveForeground();
        session.setActive(false);
        publishState(PlaybackStateCompat.STATE_STOPPED, null);
    }

    private void savePosition() {
        if (!trackReady || preparedTrack.isEmpty() || !preparedTrack.equals(getCurrentTrack()))
            return;
        if (!preparedTrack.equals(RTApplication.getPreferencesData().getLastPlayedFile()))
            RTApplication.getPreferencesData().setLastPlayedFile(preparedTrack);
        savedPlayback.edit().putString("track", preparedTrack)
                .putLong("position", soundPlayer_GetPosition()).apply();
    }

    private Notification notification() {
        String title = getCurrentTrack();
        if (!title.isEmpty() && RTApplication.getSoundSourceManager().isFile(title))
            title = FileUtils.extractFileName(title, false);
        boolean playing = focus != Focus.NONE;
        long action = playing ? PlaybackStateCompat.ACTION_PAUSE : PlaybackStateCompat.ACTION_PLAY;
        return new NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_play)
                .setContentTitle(title.isEmpty() ? getString(R.string.app_name) : title)
                .setContentIntent(openPlayer)
                .setOnlyAlertOnce(true)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .addAction(R.drawable.ic_prev, getString(R.string.playback_previous),
                        MediaButtonReceiver.buildMediaButtonPendingIntent(this,
                                PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS))
                .addAction(playing ? R.drawable.ic_pause : R.drawable.ic_play,
                        getString(playing ? R.string.playback_pause : R.string.playback_play),
                        MediaButtonReceiver.buildMediaButtonPendingIntent(this, action))
                .addAction(R.drawable.ic_next, getString(R.string.playback_next),
                        MediaButtonReceiver.buildMediaButtonPendingIntent(this,
                                PlaybackStateCompat.ACTION_SKIP_TO_NEXT))
                .setStyle(new androidx.media.app.NotificationCompat.MediaStyle()
                        .setShowActionsInCompactView(0, 1, 2)
                        .setMediaSession(session.getSessionToken()))
                .build();
    }

    private void promote() {
        startForeground(NOTIFICATION_ID, notification());
        foreground = true;
    }

    private void leaveForeground() {
        if (foreground)
            stopForeground(STOP_FOREGROUND_REMOVE);
        foreground = false;
        if (started)
            stopSelf();
        started = false;
    }

    public void onPlayerState(int playbackState, boolean playing) {
        main.removeCallbacks(positionCheckpoint);
        if (playing)
            main.postDelayed(positionCheckpoint, 10000);
        if (focus == Focus.WAITING || focus == Focus.INTERRUPTED) {
            publishState(PlaybackStateCompat.STATE_BUFFERING, null);
            return;
        }
        if (playbackState == Player.STATE_READY) {
            if (!trackReady) {
                trackReady = true;
                savePosition();
            }
            String title = getCurrentTrack();
            if (RTApplication.getSoundSourceManager().isFile(title))
                title = FileUtils.extractFileName(title, false);
            session.setMetadata(new MediaMetadataCompat.Builder()
                    .putString(MediaMetadataCompat.METADATA_KEY_TITLE, title)
                    .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, soundPlayer_GetDuration())
                    .build());
            publishState(playing ? PlaybackStateCompat.STATE_PLAYING
                    : PlaybackStateCompat.STATE_PAUSED, null);
        } else if (playbackState == Player.STATE_BUFFERING) {
            publishState(focus == Focus.HELD ? PlaybackStateCompat.STATE_BUFFERING
                    : PlaybackStateCompat.STATE_PAUSED, null);
        }
    }

    public void onAudioBecomingNoisy() {
        pausePlayback();
    }

    public void onPlaybackError(Exception exception) {
        android.util.Log.w("RTPlayer", "Playback failed", exception);
        stopPlayback();
        publishState(PlaybackStateCompat.STATE_ERROR, getString(R.string.playback_error));
    }

    private void publishState(int state, String error) {
        PlaybackStateCompat.Builder builder = new PlaybackStateCompat.Builder()
                .setActions(ACTIONS)
                .setState(state, soundPlayer_GetPosition(),
                        state == PlaybackStateCompat.STATE_PLAYING ? 1 : 0);
        if (error != null)
            builder.setErrorMessage(PlaybackStateCompat.ERROR_CODE_APP_ERROR, error);
        session.setPlaybackState(builder.build());
        if (foreground)
            refreshMediaNotification();
    }

    @SuppressLint("NotificationPermission") // Notifications tied to a media session are exempt.
    private void refreshMediaNotification() {
        getSystemService(NotificationManager.class).notify(NOTIFICATION_ID, notification());
    }

    private final MediaSessionCompat.Callback callback = new MediaSessionCompat.Callback() {
        @Override
        public void onPlay() {
            String track = getCurrentTrack();
            if (track.isEmpty())
                playSelection(RTApplication.getPreferencesData().getLastPlayedFile());
            else
                play(track);
        }

        @Override
        public void onPause() {
            pausePlayback();
        }

        @Override
        public void onStop() {
            stopPlayback();
        }

        @Override
        public void onSeekTo(long position) {
            player.sendCommand(spcSetPosition, position);
        }

        @Override
        public void onSkipToNext() {
            toggleTrack(true);
        }

        @Override
        public void onSkipToPrevious() {
            toggleTrack(false);
        }

        @Override
        public boolean onMediaButtonEvent(Intent intent) {
            KeyEvent event = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_KEY_EVENT, KeyEvent.class);
            if (event == null)
                return super.onMediaButtonEvent(intent);
            for (MediaButtonsMapper.MediaButton button : mediaButtonsMapper.mediaButtons) {
                if (button.keyCode != event.getKeyCode()
                        || button.action == MediaButtonsMapper.MediaButtonActionType.mbaNone)
                    continue;
                if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                    switch (button.action) {
                        case mbaNext: onSkipToNext(); break;
                        case mbaPrev: onSkipToPrevious(); break;
                        case mbaPlayPause:
                            if (focus == Focus.NONE) onPlay();
                            else onPause();
                            break;
                        case mbaMute:
                            muted = !muted;
                            applyVolume();
                            break;
                    }
                }
                return true;
            }
            return super.onMediaButtonEvent(intent);
        }
    };

    public class MediaServiceBinder extends Binder {
        public RTMediaService getService() {
            return RTMediaService.this;
        }

        public MediaSessionCompat.Token getMediaSessionToken() {
            return session.getSessionToken();
        }
    }

    public long soundPlayer_GetPosition() {
        return player.sendCommand(spcGetPosition);
    }

    public long soundPlayer_GetDuration() {
        return player.sendCommand(spcGetDuration);
    }

    public void soundPlayer_SetVolume(long value) {
        volume = Math.max(0, Math.min(100, value));
        applyVolume();
    }

    private void applyVolume() {
        player.sendCommand(spcSetVolume, muted ? 0 : volume * duckPercent / 100);
    }
}
