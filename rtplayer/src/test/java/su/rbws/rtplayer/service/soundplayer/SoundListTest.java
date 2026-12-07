package su.rbws.rtplayer.service.soundplayer;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;

import su.rbws.rtplayer.SoundItem;
import su.rbws.rtplayer.preference.PreferencesAbstract.RepeatMode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

public class SoundListTest {
    @Rule
    public TemporaryFolder directory = new TemporaryFolder();

    private final SoundList tracks = new SoundList();

    @Test
    public void repeatAllTraversesSecondUsbAndWrapsWithinIt() throws IOException {
        File primary = directory.newFolder("usb0");
        File secondary = directory.newFolder("usb1");
        File albumA = directory.newFolder("usb1", "A");
        File nestedAlbum = directory.newFolder("usb1", "B", "Live");
        track(primary, "other.mp3");
        String rootTrack = track(secondary, "intro.mp3");
        String first = track(albumA, "first.flac");
        String second = track(nestedAlbum, "second.ogg");

        assertEquals(first, adjacent(rootTrack, true, primary, secondary));
        assertEquals(second, adjacent(first, true, primary, secondary));
        assertEquals(rootTrack, adjacent(second, true, primary, secondary));
        assertEquals(second, adjacent(rootTrack, false, primary, secondary));
        assertEquals(first, adjacent(second, false, primary, secondary));
    }

    @Test
    public void shuffleWithTwoFilesAndLargeHistoryAlwaysFindsAnotherFile() throws IOException {
        File folder = directory.newFolder("music");
        String first = track(folder, "first.mp3");
        String second = track(folder, "second.mp3");
        assertEquals(second, tracks.getAdjacentFile(first, true, true,
                RepeatMode.repFolder, 500, path(folder), ""));
        assertEquals(first, tracks.getAdjacentFile(second, false, true,
                RepeatMode.repFolder, 500, path(folder), ""));
    }

    @Test
    public void radioQueueWrapsInBothDirections() {
        SoundItem first = station("https://example.test/first");
        SoundItem second = station("https://example.test/second");
        tracks.setRadioQueue(Arrays.asList(first, second));

        assertEquals(first.location, tracks.getAdjacentStation(second.location, true));
        assertEquals(second.location, tracks.getAdjacentStation(first.location, false));
        assertFalse(tracks.getAdjacentStation("https://example.test/removed", true)
                .equals(first.location));
    }

    private String adjacent(String track, boolean next, File primary, File secondary) {
        return tracks.getAdjacentFile(track, next, false, RepeatMode.repAll,
                0, path(primary), path(secondary));
    }

    private SoundItem station(String url) {
        SoundItem item = new SoundItem();
        item.state = SoundItem.SourceItemType.fiRadioStation;
        item.location = url;
        return item;
    }

    private String track(File folder, String name) throws IOException {
        File file = new File(folder, name);
        if (!file.createNewFile())
            throw new IOException("File already exists: " + file);
        return path(file);
    }

    private String path(File file) {
        return file.getAbsolutePath().replace(File.separatorChar, '/');
    }
}
