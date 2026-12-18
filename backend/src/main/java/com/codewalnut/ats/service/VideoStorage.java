package com.codewalnut.ats.service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

/**
 * Interview videos on disk (ADR-0030): a folder that, on Railway, is a mounted volume
 * (ATS_MEDIA_DIR=/data/media). Keys are made by the app, never taken from a request.
 */
@Slf4j
@Service
public class VideoStorage {

    private final Path root;
    /** True when the configured folder wasn't writable and a temporary one is used (lost on deploy). */
    private final boolean temporary;

    public VideoStorage(@Value("${ats.media.dir:data/media}") String dir) {
        Path wanted = Path.of(dir).toAbsolutePath().normalize();
        this.root = usable(wanted);
        this.temporary = !root.equals(wanted);
    }

    /** Free and total bytes of the disk the videos are on; -1 when it can't be read. */
    public record Space(long freeBytes, long totalBytes, boolean temporary, String folder) {}

    public Space space() {
        try {
            var store = Files.getFileStore(root);
            return new Space(store.getUsableSpace(), store.getTotalSpace(), temporary, root.toString());
        } catch (IOException e) {
            return new Space(-1, -1, temporary, root.toString());
        }
    }

    /**
     * The configured folder if the app can write there; otherwise a folder in the temp directory,
     * so uploads still work (but don't survive a redeploy) and the log says what to fix.
     */
    static Path usable(Path wanted) {
        if (writable(wanted)) {
            log.info("Interview videos are saved in {}", wanted);
            return wanted;
        }
        Path fallback = Path.of(System.getProperty("java.io.tmpdir"), "ats-media").toAbsolutePath().normalize();
        // Create it now, so the folder exists (and its space can be measured) before the first upload.
        if (!writable(fallback)) {
            log.error("Can't write interview videos to {} or to {}: uploads will fail until ATS_MEDIA_DIR points to a writable folder.",
                wanted, fallback);
        }
        log.error("Can't write interview videos to {} (ATS_MEDIA_DIR). Using {} instead, which is lost on every deploy. "
                + "On Railway: mount a volume and set ATS_MEDIA_DIR to a folder on it (see docs/deploy-railway.md).", wanted, fallback);
        return fallback;
    }

    private static boolean writable(Path dir) {
        try {
            Files.createDirectories(dir);
            Path probe = Files.createTempFile(dir, "probe-", ".tmp");
            Files.delete(probe);
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    /** Writes the stream to the key (replacing any file there) and returns its size in bytes. */
    public long save(String key, InputStream data) {
        Path target = resolve(key);
        try {
            Files.createDirectories(target.getParent());
            Path tmp = Files.createTempFile(target.getParent(), "upload-", ".part");
            try {
                long size = Files.copy(data, tmp, StandardCopyOption.REPLACE_EXISTING);
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                return size;
            } finally {
                Files.deleteIfExists(tmp);
            }
        } catch (IOException e) {
            log.error("Couldn't save interview video {}: {}", key, e.toString());
            throw new StorageUnavailableException();
        }
    }

    /** The file for streaming (Spring serves byte ranges, so the player can seek), or null if it's gone. */
    public Resource load(String key) {
        Path file = resolve(key);
        return Files.isRegularFile(file) ? new FileSystemResource(file) : null;
    }

    public void delete(String key) {
        try {
            Files.deleteIfExists(resolve(key));
            Files.deleteIfExists(resolve(key + MP4));
        } catch (IOException e) {
            log.warn("Couldn't delete video {}: {}", key, e.getMessage());
        }
    }

    private static final String MP4 = ".mp4";
    private static final long CONVERT_SECONDS = 180;
    private final java.util.concurrent.ConcurrentHashMap<String, Object> converting = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * An MP4 copy of a recording, for iPhones and Safari, which can't play the WebM that Chrome records. Made with
     * ffmpeg the first time it's asked for, then kept next to the original. Null when the original is missing or
     * ffmpeg isn't installed or fails (the player then falls back to the original).
     */
    public Resource loadMp4(String key, boolean audioOnly) {
        Path src = resolve(key);
        Path out = resolve(key + MP4);
        if (!Files.isRegularFile(src)) {
            return null;
        }
        Object lock = converting.computeIfAbsent(key, k -> new Object());
        synchronized (lock) {
            try {
                if (!Files.isRegularFile(out) || Files.size(out) == 0) {
                    convert(src, out, audioOnly);
                }
                return Files.isRegularFile(out) && Files.size(out) > 0 ? new FileSystemResource(out) : null;
            } catch (IOException e) {
                log.warn("Couldn't make an MP4 of {}: {}", key, e.getMessage());
                return null;
            } finally {
                converting.remove(key);
            }
        }
    }

    private static void convert(Path src, Path out, boolean audioOnly) throws IOException {
        Path tmp = out.resolveSibling(out.getFileName() + ".part.mp4");
        java.util.List<String> cmd = new java.util.ArrayList<>(java.util.List.of("ffmpeg", "-y", "-v", "error", "-i", src.toString()));
        if (audioOnly) {
            cmd.addAll(java.util.List.of("-vn"));
        } else {
            cmd.addAll(java.util.List.of("-c:v", "libx264", "-preset", "veryfast", "-crf", "28", "-pix_fmt", "yuv420p",
                    "-vf", "scale='min(640,iw)':-2"));
        }
        cmd.addAll(java.util.List.of("-c:a", "aac", "-b:a", "64k", "-movflags", "+faststart", tmp.toString()));
        Process p;
        try {
            p = new ProcessBuilder(cmd).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        } catch (IOException e) {
            throw new IOException("ffmpeg isn't installed", e);
        }
        try {
            if (!p.waitFor(CONVERT_SECONDS, java.util.concurrent.TimeUnit.SECONDS)) {
                p.destroyForcibly();
                throw new IOException("ffmpeg took too long");
            }
            if (p.exitValue() != 0) {
                throw new IOException("ffmpeg failed (" + p.exitValue() + ")");
            }
            Files.move(tmp, out, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            p.destroyForcibly();
            throw new IOException("interrupted");
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    /**
     * AINT-41: the recording's sound as mono Ogg Opus (48 kHz, as Opus decodes) for speech-to-text (small enough to send inline).
     * Throws IOException when the file is missing or ffmpeg isn't installed or fails.
     */
    public byte[] speechAudio(String key) throws IOException {
        Path src = resolve(key);
        if (!Files.isRegularFile(src)) {
            throw new IOException("recording missing");
        }
        Path tmp = Files.createTempFile("speech-", ".ogg");
        try {
            java.util.List<String> cmd = java.util.List.of("ffmpeg", "-y", "-v", "error", "-i", src.toString(), "-vn", "-ac", "1",
                    "-ar", "48000", "-c:a", "libopus", "-b:a", "24k", "-f", "ogg", tmp.toString());
            Process p;
            try {
                p = new ProcessBuilder(cmd).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
            } catch (IOException e) {
                throw new IOException("ffmpeg isn't installed", e);
            }
            try {
                if (!p.waitFor(CONVERT_SECONDS, java.util.concurrent.TimeUnit.SECONDS)) {
                    p.destroyForcibly();
                    throw new IOException("ffmpeg took too long");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                p.destroyForcibly();
                throw new IOException("interrupted");
            }
            if (p.exitValue() != 0) {
                throw new IOException("ffmpeg failed (" + p.exitValue() + ")");
            }
            return Files.readAllBytes(tmp);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    /** The server couldn't write the file (disk full, folder not writable); shown as 503 with a plain message. */
    public static class StorageUnavailableException extends RuntimeException {
        public StorageUnavailableException() {
            super("The server couldn't save your recording right now. Please try uploading again in a minute; "
                    + "if it keeps failing, message the CodeWalnut team.");
        }
    }

    private Path resolve(String key) {
        Path p = root.resolve(key).normalize();
        if (!p.startsWith(root)) {
            throw new IllegalArgumentException("Bad storage key");
        }
        return p;
    }
}
