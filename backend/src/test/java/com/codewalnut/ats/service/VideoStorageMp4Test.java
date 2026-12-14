package com.codewalnut.ats.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.Resource;

/** MP4 copies of Chrome's WebM recordings, for iPhones and Safari (AINT-36). Needs ffmpeg; skipped without it. */
class VideoStorageMp4Test {

    @TempDir
    Path dir;

    private static boolean ffmpeg() {
        try {
            Process p = new ProcessBuilder("ffmpeg", "-version").redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
            return p.waitFor(10, TimeUnit.SECONDS) && p.exitValue() == 0;
        } catch (Exception e) {
            return false;
        }
    }

    private Path webm(String name, boolean video) throws Exception {
        Path out = dir.resolve(name);
        var cmd = video
                ? new ProcessBuilder("ffmpeg", "-y", "-v", "error", "-f", "lavfi", "-i", "testsrc=size=320x240:rate=15", "-f", "lavfi",
                        "-i", "sine=frequency=440", "-t", "1", "-c:v", "libvpx", "-c:a", "libopus", out.toString())
                : new ProcessBuilder("ffmpeg", "-y", "-v", "error", "-f", "lavfi", "-i", "sine=frequency=440", "-t", "1",
                        "-c:a", "libopus", out.toString());
        Process p = cmd.redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        assertThat(p.waitFor(60, TimeUnit.SECONDS)).isTrue();
        assumeTrue(p.exitValue() == 0, "ffmpeg can't make a test WebM here");
        return out;
    }

    private static boolean isMp4(Resource r) throws Exception {
        byte[] head = r.getInputStream().readNBytes(12);
        return new String(head, 4, 4, java.nio.charset.StandardCharsets.US_ASCII).equals("ftyp");
    }

    @Test
    void makesAndKeepsAnMp4CopyThenDeletesItWithTheRecording() throws Exception {
        assumeTrue(ffmpeg(), "ffmpeg not installed");
        VideoStorage storage = new VideoStorage(dir.toString());
        storage.save("a/video.webm", Files.newInputStream(webm("v.webm", true)));
        storage.save("a/voice.webm", Files.newInputStream(webm("s.webm", false)));

        Resource mp4 = storage.loadMp4("a/video.webm", false);
        assertThat(mp4).isNotNull();
        assertThat(isMp4(mp4)).isTrue();
        long made = Files.getLastModifiedTime(dir.resolve("a/video.webm.mp4")).toMillis();
        assertThat(Files.getLastModifiedTime(storage.loadMp4("a/video.webm", false).getFile().toPath()).toMillis()).isEqualTo(made);

        Resource voice = storage.loadMp4("a/voice.webm", true);
        assertThat(voice).isNotNull();
        assertThat(isMp4(voice)).isTrue();

        storage.delete("a/video.webm");
        assertThat(dir.resolve("a/video.webm")).doesNotExist();
        assertThat(dir.resolve("a/video.webm.mp4")).doesNotExist();
    }

    @Test
    void aBrokenOrMissingRecordingGivesNoCopy() throws Exception {
        VideoStorage storage = new VideoStorage(dir.toString());
        assertThat(storage.loadMp4("missing.webm", false)).isNull();
        storage.save("broken.webm", new ByteArrayInputStream(new byte[] {1, 2, 3}));
        assertThat(storage.loadMp4("broken.webm", false)).isNull();
        assertThat(dir.resolve("broken.webm.mp4")).doesNotExist();
    }
}
