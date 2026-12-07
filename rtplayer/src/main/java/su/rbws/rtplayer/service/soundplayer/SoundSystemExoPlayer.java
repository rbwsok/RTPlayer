package su.rbws.rtplayer.service.soundplayer;

import android.content.Context;
import android.content.Intent;
import androidx.media3.common.C;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;

import androidx.media3.common.MediaItem;
import androidx.media3.exoplayer.ExoPlayer;

import su.rbws.rtplayer.service.RTMediaService;

public class SoundSystemExoPlayer extends SoundSystemAbstract {
    ExoPlayer player;

    public SoundSystemExoPlayer(Context context) {
        super(context);

        player = new ExoPlayer.Builder(context).build();
        player.setWakeMode(C.WAKE_MODE_LOCAL);
        player.setHandleAudioBecomingNoisy(true);
        player.addListener(exoPlayerListener);
    }

    ExoPlayer.Listener exoPlayerListener = new ExoPlayer.Listener() {
        @Override
        public void onEvents(Player source, Player.Events events) {
            RTMediaService service = (RTMediaService) context;
            service.onPlayerState(source.getPlaybackState(), source.isPlaying());
        }

        @Override
        public void onPlaybackStateChanged(int state) {
            if (state == Player.STATE_READY)
                context.sendBroadcast(new Intent(ACTION_PLAYFILE).setPackage(context.getPackageName()));
            if (state == Player.STATE_ENDED)
                ((RTMediaService) context).mediaServiceNext();
        }

        @Override
        public void onPlayWhenReadyChanged(boolean playWhenReady, int reason) {
            if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY)
                ((RTMediaService) context).onAudioBecomingNoisy();
        }

        @Override
        public void onPlayerError(PlaybackException error) {
            ((RTMediaService) context).onPlaybackError(error);
        }
    };

    @Override
    public void play(String filename) {

        if (player != null) {
            try {
                player.setMediaItem(MediaItem.fromUri(filename));
                player.prepare();
                player.play();
            } catch (RuntimeException error) {
                ((RTMediaService) context).onPlaybackError(error);
            }
        }
    }

    @Override
    public void stop() {
        if (player != null) {
            player.stop();
            player.clearMediaItems();
            player.setPlayWhenReady(false);
        }
    }

    @Override
    public void release() {
        player.release();
    }

    @Override
    public void pause() {
        if (player != null) {
            player.pause();
            player.setPlayWhenReady(false);
         }
    }

    @Override
    public void resume() {
        if (player != null) {
            player.play();
            player.setPlayWhenReady(true);
        }
    }

    @Override
    public void setPosition(long value) {
        if (player.isCurrentMediaItemSeekable() || player.getPlaybackState() == Player.STATE_BUFFERING)
            player.seekTo(value);
    }

    @Override
    public long getPosition() {
        long result = 0;

        if (player != null) {
            result = player.getCurrentPosition();
        }

        if (result < 0)
            result = 0;

        return result;
    }

    @Override
    public long getDuration() {
        long result = 0;

        if (player != null) {
            result = player.getDuration();
        }

        if (result < 0)
            result = 0;

        return result;
    }

    @Override
    public void setVolume(long value) {
        if (player != null) {
            player.setVolume(value / 100.0f);
        }
    }

    public long getVolume() {
        long result = 0;
        if (player != null) {
            float volume = player.getVolume();
            result = (long)(volume * 100.0f);
        }

        return result;
    }


    @Override
    public boolean getIsPlayed() {
        return player.isPlaying();
    }

}
