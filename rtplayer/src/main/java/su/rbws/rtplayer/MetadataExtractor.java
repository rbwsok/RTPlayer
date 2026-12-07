package su.rbws.rtplayer;

import android.media.MediaMetadataRetriever;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

public class MetadataExtractor {
    private static final int MAX_PENDING = 64;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final LruCache<String, Metadata> cache = new LruCache<>(256);
    private final Set<String> pending = new HashSet<>();
    private Consumer<String> listener;
    private int generation;

    private static class Metadata {
        final String artist;
        final String album;
        final String title;

        Metadata(String artist, String album, String title) {
            this.artist = artist;
            this.album = album;
            this.title = title;
        }
    }

    public void setListener(Consumer<String> listener) {
        this.listener = listener;
    }

    public void invalidate() {
        generation++;
        cache.evictAll();
    }

    public void request(SoundItem item) {
        String path = item.getFullName();
        Metadata result = cache.get(path);
        if (result != null) {
            item.artist = result.artist;
            item.album = result.album;
            item.title = result.title;
            item.metadataAcquired = true;
        } else if (pending.size() < MAX_PENDING && pending.add(path)) {
            int requestGeneration = generation;
            worker.execute(() -> {
                Metadata metadata = extract(path);
                main.post(() -> {
                    pending.remove(path);
                    if (requestGeneration == generation)
                        cache.put(path, metadata);
                    if (listener != null)
                        listener.accept(path);
                });
            });
        }
    }

    private Metadata extract(String path) {
        String fallback = FileUtils.extractFileName(path, false);
        String artist = null;
        String album = null;
        String title = null;
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(path);
            artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST);
            album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM);
            title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE);
        } catch (RuntimeException ignored) {
            // A file may be incomplete or disappear when the USB drive is removed.
        } finally {
            try {
                retriever.release();
            } catch (Exception ignored) {
                // Some platform versions report a failing native release.
            }
        }

        if (title == null || title.isEmpty()) {
            int dot = fallback.indexOf('.');
            title = dot >= 0 && Utils.isDigit(fallback.substring(0, dot))
                    ? fallback.substring(dot + 1).trim() : fallback;
        }
        return new Metadata(artist == null ? "" : artist, album == null ? "" : album, title);
    }
}

