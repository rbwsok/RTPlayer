package su.rbws.rtplayer.service.soundplayer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import su.rbws.rtplayer.FileUtils;
import su.rbws.rtplayer.SoundItem;
import su.rbws.rtplayer.preference.PreferencesAbstract.RepeatMode;

final class SoundList {
    private final ArrayList<String> recent = new ArrayList<>();
    private List<String> radioQueue = Collections.emptyList();

    void setRadioQueue(List<SoundItem> stations) {
        List<String> urls = new ArrayList<>();
        for (SoundItem station : stations) {
            if (station.state == SoundItem.SourceItemType.fiRadioStation
                    || station.state == SoundItem.SourceItemType.fiRadioFavoriteStation)
                urls.add(station.location);
        }
        radioQueue = urls;
    }

    String getAdjacentStation(String track, boolean next) {
        int index = radioQueue.indexOf(track);
        if (index < 0)
            return "";
        return radioQueue.get(Math.floorMod(index + (next ? 1 : -1), radioQueue.size()));
    }

    // Called on the file worker with a snapshot of the playback preferences.
    String getAdjacentFile(String track, boolean next, boolean shuffle, RepeatMode repeat,
                           int historyDepth, String primaryRoot, String secondaryRoot) {
        if (!shuffle && repeat == RepeatMode.repNone)
            return "";
        if (!shuffle && repeat == RepeatMode.repOneSound)
            return track;

        String folder = FileUtils.extractFilePath(track);
        ArrayList<String> files = new ArrayList<>();
        if (!FileUtils.createFileList(folder, files) || files.isEmpty())
            return "";
        if (shuffle)
            return randomFile(files, track, historyDepth);

        int index = files.indexOf(track);
        if (index < 0)
            return "";
        int adjacent = index + (next ? 1 : -1);
        if (repeat == RepeatMode.repFolder)
            return files.get(Math.floorMod(adjacent, files.size()));
        if (adjacent >= 0 && adjacent < files.size())
            return files.get(adjacent);

        String root = playbackRoot(track, folder, primaryRoot, secondaryRoot);
        return adjacentFolder(folder, root, next);
    }

    private String randomFile(ArrayList<String> files, String track, int depth) {
        if (files.size() == 1)
            return files.get(0);
        recent.remove(track);
        recent.add(track);
        int limit = Math.min(Math.max(0, depth), files.size() - 1);
        recent.subList(0, Math.max(0, recent.size() - limit)).clear();
        files.removeAll(recent);
        return files.get(ThreadLocalRandom.current().nextInt(files.size()));
    }

    private String playbackRoot(String track, String folder, String primary, String secondary) {
        String root = "";
        for (String configured : new String[]{primary, secondary}) {
            if (FileUtils.isInsideDirectory(configured, track) && configured.length() > root.length())
                root = FileUtils.excludePathDelimiter(configured);
        }
        return root.isEmpty() ? folder : root;
    }

    private String adjacentFolder(String folder, String root, boolean next) {
        if (next) {
            String child = edgeChild(folder, true);
            if (!child.isEmpty())
                return child;
        }

        while (!folder.equals(root) && !Thread.currentThread().isInterrupted()) {
            String parent = FileUtils.removeLastFolder(folder);
            if (parent.isEmpty() || parent.equals(folder))
                break;
            ArrayList<String> siblings = new ArrayList<>();
            FileUtils.createFolderList(parent, siblings);
            int index = siblings.indexOf(folder);
            if (index >= 0) {
                int step = next ? 1 : -1;
                for (int i = index + step; i >= 0 && i < siblings.size(); i += step) {
                    String track = edgeTrack(siblings.get(i), next);
                    if (!track.isEmpty())
                        return track;
                }
            }
            if (!next) {
                String track = edgeFile(parent, false);
                if (!track.isEmpty())
                    return track;
            }
            folder = parent;
        }
        return edgeTrack(root, next);
    }

    private String edgeChild(String directory, boolean first) {
        if (Thread.currentThread().isInterrupted())
            return "";
        ArrayList<String> children = new ArrayList<>();
        FileUtils.createFolderList(directory, children);
        if (!first)
            Collections.reverse(children);
        for (String child : children) {
            String track = edgeTrack(child, first);
            if (!track.isEmpty())
                return track;
        }
        return "";
    }

    private String edgeTrack(String directory, boolean first) {
        String track = first ? edgeFile(directory, true) : edgeChild(directory, false);
        if (!track.isEmpty())
            return track;
        return first ? edgeChild(directory, true) : edgeFile(directory, false);
    }

    private String edgeFile(String directory, boolean first) {
        if (Thread.currentThread().isInterrupted())
            return "";
        ArrayList<String> files = new ArrayList<>();
        if (!FileUtils.createFileList(directory, files) || files.isEmpty())
            return "";
        return files.get(first ? 0 : files.size() - 1);
    }
}

