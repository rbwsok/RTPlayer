package su.rbws.rtplayer.service.soundplayer;

import android.content.Context;

import androidx.annotation.NonNull;

import java.util.function.Supplier;
import su.rbws.rtplayer.preference.PreferencesData;

import su.rbws.rtplayer.RTApplication;

public class SoundPlayer {

    // подсистема воспроизведения звуков (MediaPlayer и т.д.)
    private final SoundSystemAbstract soundSystem;
    private final SoundList tracks = new SoundList();
    private String currentTrack = "";

    // команды плееру
    public enum SoundPlayerCommand {spcNone, spcPlay, spcPause, spcResume, spcStop, spcSetPosition,
        spcGetPosition, spcGetDuration, spcSetVolume, spcGetVolume, spcGetIsPlayed}

    public SoundPlayer(Context context) {
        soundSystem = new SoundSystemExoPlayer(context);
    }

    public long sendCommand(SoundPlayerCommand command) {
        return sendCommand(command, "", 0);
    }

    public long sendCommand(SoundPlayerCommand command, String param1) {
        return sendCommand(command, param1, 0);
    }

    public long sendCommand(SoundPlayerCommand command, long param2) {
        return sendCommand(command, "", param2);
    }

    public long sendCommand(@NonNull SoundPlayerCommand command, String param1, long param2) {
        long result = 0;

        switch (command) {
            case spcNone:
                break;
            case spcPlay:
                currentTrack = param1;
                soundSystem.play(param1);
                break;
            case spcPause:
                soundSystem.pause();
                break;
            case spcResume:
                soundSystem.resume();
                break;
            case spcStop:
                soundSystem.stop();
                break;
            case spcSetPosition:
                soundSystem.setPosition(param2);
                break;
            case spcGetPosition:
                result = soundSystem.getPosition();
                break;
            case spcGetDuration:
                result = soundSystem.getDuration();
                break;
            case spcSetVolume:
                soundSystem.setVolume(param2);
                break;
            case spcGetVolume:
                result = soundSystem.getVolume();
                break;
            case spcGetIsPlayed:
                if (soundSystem.getIsPlayed())
                    result = 1;
                break;
        }

        return result;
    }

    public String getCurrentTrack() {
        return currentTrack;
    }

    public void setRadioQueue(java.util.List<su.rbws.rtplayer.SoundItem> stations) {
        tracks.setRadioQueue(stations);
    }

    public String getAdjacentStation(boolean next) {
        return tracks.getAdjacentStation(currentTrack, next);
    }

    public Supplier<String> fileNavigation(boolean next) {
        String track = currentTrack;
        PreferencesData preferences = RTApplication.getPreferencesData();
        boolean shuffle = preferences.getShuffleMode() != 0;
        var repeat = preferences.getRepeatMode();
        int historyDepth = preferences.getMaxDepthRecent();
        String primary = preferences.getBaseDirectory();
        String secondary = preferences.getAdditionalDirectory();
        return () -> tracks.getAdjacentFile(track, next, shuffle, repeat, historyDepth, primary, secondary);
    }

    public void release() {
        soundSystem.release();
    }
}
