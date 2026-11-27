package com.tinyclass.storage;

import com.tinyclass.common.api.ApiException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class UploadMediaTests {
    private static final String FFMPEG = System.getenv().getOrDefault("TINYCLASS_FFMPEG", "ffmpeg");
    private final UploadMedia media = new UploadMedia(new SubmissionMediaConverter(FFMPEG));
    @TempDir Path temporary;

    @Test void acceptsAudioMp4AliasesAndValidatesTheTrackType() throws IOException {
        byte[] audio = mp4Descriptor("soun");
        var part = new MockMultipartFile("file", "phone.M4A", "audio/x-m4a", audio);
        try (var prepared = media.prepare(part, "SUBMISSION_ASSET", Set.of("AUDIO"));
             var source = prepared.open()) {
            assertThat(prepared.mime()).isEqualTo("audio/mp4");
            assertThat(prepared.extension()).isEqualTo("m4a");
            assertThat(prepared.size()).isEqualTo(audio.length);
            assertThat(source.readAllBytes()).isEqualTo(audio);
        }
        assertThatThrownBy(() -> media.prepare(part, "SUBMISSION_ASSET", Set.of("VIDEO")))
                .isInstanceOfSatisfying(ApiException.class, error -> assertThat(error.code()).isEqualTo("RESPONSE_TYPE_NOT_ALLOWED"));

        var renamedVideo = new MockMultipartFile("file", "video.m4a", "audio/mp4", mp4Descriptor("vide"));
        assertThatThrownBy(() -> media.prepare(renamedVideo, "SUBMISSION_ASSET", Set.of("AUDIO")))
                .isInstanceOfSatisfying(ApiException.class, error -> assertThat(error.code()).isEqualTo("UNSUPPORTED_FILE_TYPE"));
    }

    @Test void convertsQuickTimeAndBrowserAudioAndDeletesTemporaryFiles() throws Exception {
        assumeTrue(ffmpegAvailable(), "Requires FFmpeg with libx264");
        Path video = temporary.resolve("sample.mov");
        runFfmpeg("-f", "lavfi", "-i", "color=c=blue:s=16x16:d=0.2", "-c:v", "libx264", video.toString());
        var part = new MockMultipartFile("file", "phone.mov", "video/quicktime", Files.readAllBytes(video));
        Path convertedVideo;
        try (var prepared = media.prepare(part, "SUBMISSION_ASSET", Set.of("VIDEO"))) {
            convertedVideo = prepared.converted().output();
            assertThat(prepared.name()).isEqualTo("phone.mp4");
            assertThat(prepared.mime()).isEqualTo("video/mp4");
            assertThat(prepared.size()).isPositive();
            runFfmpeg("-i", convertedVideo.toString(), "-map", "0:v:0", "-f", "null", "-");
        }
        assertThat(convertedVideo.getParent()).doesNotExist();

        Path webm = temporary.resolve("sample.weba");
        runFfmpeg("-f", "lavfi", "-i", "sine=frequency=440:duration=0.2", "-c:a", "libopus", "-f", "webm", webm.toString());
        var recording = new MockMultipartFile("file", "recording.weba", "audio/webm;codecs=opus", Files.readAllBytes(webm));
        try (var prepared = media.prepare(recording, "SUBMISSION_ASSET", Set.of("AUDIO"));
             var source = prepared.open()) {
            assertThat(prepared.name()).isEqualTo("recording.m4a");
            assertThat(prepared.mime()).isEqualTo("audio/mp4");
            assertThat(Mp4Tracks.isAudioOnly(source, prepared.size())).isTrue();
        }
    }

    @Test void acceptsIsoMp4VideoWithAnIsomBrandAndARealVideoTrack() throws IOException {
        byte[] video = Files.readAllBytes(Path.of("../frontend/e2e/fixtures/colors.mp4"));
        var part = new MockMultipartFile("file", "colors.mp4", "video/mp4", video);
        try (var prepared = media.prepare(part, "LESSON_ASSET", Set.of())) {
            assertThat(prepared.mime()).isEqualTo("video/mp4");
            assertThat(prepared.size()).isEqualTo(video.length);
        }
    }

    private static byte[] mp4Descriptor(String track) throws IOException {
        byte[] handler = new byte[24];
        System.arraycopy(track.getBytes(StandardCharsets.US_ASCII), 0, handler, 8, 4);
        byte[] info = box("ftyp", new byte[] {'M', '4', 'A', ' ', 0, 0, 0, 0, 'M', '4', 'A', ' '});
        byte[] movie = box("moov", box("trak", box("mdia", box("hdlr", handler))));
        var file = new ByteArrayOutputStream();
        file.write(info);
        file.write(movie);
        return file.toByteArray();
    }

    private static byte[] box(String type, byte[] body) throws IOException {
        var encoded = new ByteArrayOutputStream();
        try (var data = new DataOutputStream(encoded)) {
            data.writeInt(8 + body.length);
            data.writeBytes(type);
            data.write(body);
        }
        return encoded.toByteArray();
    }

    private boolean ffmpegAvailable() throws InterruptedException {
        try {
            return process(FFMPEG, "-version");
        } catch (IOException missing) {
            return false;
        }
    }

    private void runFfmpeg(String... args) throws Exception {
        var command = new java.util.ArrayList<>(java.util.List.of(FFMPEG, "-nostdin", "-hide_banner", "-loglevel", "error"));
        command.addAll(java.util.List.of(args));
        assertThat(process(command.toArray(String[]::new))).isTrue();
    }

    private boolean process(String... command) throws IOException, InterruptedException {
        var process = new ProcessBuilder(command)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.INHERIT)
                .start();
        if (!process.waitFor(20, TimeUnit.SECONDS)) {
            process.destroyForcibly();
            return false;
        }
        return process.exitValue() == 0;
    }
}
