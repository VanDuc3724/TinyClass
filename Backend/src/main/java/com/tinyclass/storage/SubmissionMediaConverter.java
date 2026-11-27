package com.tinyclass.storage;

import com.tinyclass.common.api.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

@Component
class SubmissionMediaConverter {
    private static final Logger log = LoggerFactory.getLogger(SubmissionMediaConverter.class);
    private final Semaphore slot = new Semaphore(1);
    private final String ffmpeg;

    SubmissionMediaConverter(@Value("${tinyclass.media.ffmpeg:${TINYCLASS_FFMPEG:ffmpeg}}") String ffmpeg) {
        this.ffmpeg = ffmpeg;
    }

    Converted convert(MultipartFile part, boolean video, long limit) {
        if (!slot.tryAcquire()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "MEDIA_PROCESSING_BUSY",
                    "Đang xử lý tệp khác. Giữ bản nháp và thử lại sau.");
        }

        Converted converted = null;
        Process process = null;
        boolean ready = false;
        try {
            Path directory = Files.createTempDirectory("tinyclass-media-");
            converted = new Converted(directory, directory.resolve("input"), directory.resolve("converted.mp4"));
            try (var input = part.getInputStream()) {
                Files.copy(input, converted.input());
            }
            var command = command(converted.input(), converted.output(), video, limit);
            process = new ProcessBuilder(command)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start();
            if (!process.waitFor(3, TimeUnit.MINUTES)) {
                throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "MEDIA_PROCESSING_TIMEOUT",
                        "Tệp mất quá nhiều thời gian xử lý. Hãy thử một tệp ngắn hơn.");
            }
            if (Files.exists(converted.output()) && Files.size(converted.output()) > limit) {
                throw new ApiException(HttpStatus.CONTENT_TOO_LARGE, "FILE_TOO_LARGE",
                        "Tệp sau khi xử lý vượt quá giới hạn cho định dạng này.");
            }
            if (process.exitValue() != 0 || !Files.exists(converted.output()) || Files.size(converted.output()) == 0) {
                throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "MEDIA_PROCESSING_FAILED",
                        "Không đọc được âm thanh hoặc video. Hãy thử một tệp khác.");
            }
            ready = true;
            return converted;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw unavailable();
        } catch (IOException failure) {
            log.warn("Could not start or read the media conversion", failure);
            throw unavailable();
        } finally {
            if (process != null && process.isAlive()) {
                process.destroyForcibly();
                var temporary = converted;
                process.onExit().thenRun(() -> {
                    temporary.close();
                    slot.release();
                });
            } else {
                if (!ready && converted != null) converted.close();
                slot.release();
            }
        }
    }

    private List<String> command(Path input, Path output, boolean video, long limit) {
        var command = new ArrayList<>(List.of(ffmpeg, "-nostdin", "-hide_banner", "-loglevel", "error", "-xerror",
                "-max_alloc", "100663296", "-filter_threads", "1", "-protocol_whitelist", "file", "-threads", "2"));
        if (video) {
            command.addAll(List.of("-f", "mov", "-enable_drefs", "0", "-use_absolute_path", "0"));
        } else {
            command.addAll(List.of("-f", "matroska"));
        }
        command.addAll(List.of("-i", input.toString(), "-map_metadata", "-1", "-map_chapters", "-1"));
        if (video) {
            command.addAll(List.of("-map", "0:V:0", "-map", "0:a:0?", "-c:v", "libx264", "-preset", "veryfast",
                    "-pix_fmt", "yuv420p", "-threads:v", "2",
                    "-vf", "scale=w='min(iw,1920)':h='min(ih,1920)':force_original_aspect_ratio=decrease:force_divisible_by=2"));
        } else {
            command.addAll(List.of("-map", "0:a:0", "-vn"));
        }
        command.addAll(List.of("-c:a", "aac", "-ac", "2", "-b:a", "128k",
                "-movflags", "+faststart", "-fs", Long.toString(limit + 1), "-f", "mp4", output.toString()));
        return command;
    }

    private static ApiException unavailable() {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "MEDIA_PROCESSING_UNAVAILABLE",
                "Tạm thời chưa xử lý được tệp. Giữ bản nháp và thử lại sau.");
    }

    record Converted(Path directory, Path input, Path output) implements AutoCloseable {
        @Override public void close() {
            for (Path path : List.of(output, input, directory)) {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException failure) {
                    log.warn("Could not remove a temporary media file", failure);
                }
            }
        }
    }
}
