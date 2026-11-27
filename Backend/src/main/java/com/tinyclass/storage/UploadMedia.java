package com.tinyclass.storage;

import com.tinyclass.common.api.ApiException;
import org.apache.tika.Tika;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.text.Normalizer;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

@Component
class UploadMedia {
    private record Kind(long limit, Set<String> extensions) {}

    private static final long MB = 1024 * 1024L;
    private static final long AUDIO_LIMIT = 20 * MB;
    private static final long VIDEO_LIMIT = 200 * MB;
    private static final String OCTET_STREAM = "application/octet-stream";
    private static final Set<String> MP4 = Set.of("audio/mp4", "video/mp4", "application/mp4");
    private static final Set<String> QUICKTIME = Set.of("video/quicktime", "video/mp4", "application/mp4");
    private static final Set<String> WEBM = Set.of("audio/webm", "video/webm");
    private static final Map<String, Kind> TYPES = Map.ofEntries(
            Map.entry("image/png", new Kind(10 * MB, Set.of("png"))),
            Map.entry("image/jpeg", new Kind(10 * MB, Set.of("jpg", "jpeg"))),
            Map.entry("image/gif", new Kind(10 * MB, Set.of("gif"))),
            Map.entry("image/webp", new Kind(10 * MB, Set.of("webp"))),
            Map.entry("application/pdf", new Kind(50 * MB, Set.of("pdf"))),
            Map.entry("video/mp4", new Kind(VIDEO_LIMIT, Set.of("mp4"))),
            Map.entry("video/webm", new Kind(VIDEO_LIMIT, Set.of("webm"))),
            Map.entry("audio/mpeg", new Kind(AUDIO_LIMIT, Set.of("mp3"))),
            Map.entry("audio/ogg", new Kind(AUDIO_LIMIT, Set.of("ogg"))),
            Map.entry("audio/vnd.wave", new Kind(AUDIO_LIMIT, Set.of("wav"))),
            Map.entry("audio/mp4", new Kind(AUDIO_LIMIT, Set.of("m4a"))));

    private final Tika tika = new Tika();
    private final SubmissionMediaConverter converter;

    UploadMedia(SubmissionMediaConverter converter) {
        this.converter = converter;
    }

    Prepared prepare(MultipartFile part, String purpose, Set<String> responses) {
        if (part.isEmpty()) throw new ApiException(HttpStatus.BAD_REQUEST, "EMPTY_FILE", "Chọn tệp có nội dung.");
        String name = Normalizer.normalize(Objects.toString(part.getOriginalFilename(), ""), Normalizer.Form.NFC).strip();
        if (name.isBlank() || name.length() > 255 || name.chars().anyMatch(Character::isISOControl)
                || name.contains("/") || name.contains("\\")) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_FILE_NAME",
                    "Tên tệp chưa hợp lệ; không chứa đường dẫn hoặc ký tự điều khiển.");
        }
        int dot = name.lastIndexOf('.');
        String extension = dot >= 0 ? name.substring(dot + 1).toLowerCase(Locale.ROOT) : "";
        String claimed = normalizeMime(Objects.toString(part.getContentType(), OCTET_STREAM).split(";", 2)[0]);
        boolean submission = "SUBMISSION_ASSET".equals(purpose);
        try {
            String detected = detect(part, extension);
            if (submission && "mov".equals(extension) && QUICKTIME.contains(detected) && matches(claimed, QUICKTIME)) {
                validateResponse("video/quicktime", responses);
                return convert(part, name.substring(0, dot), true, VIDEO_LIMIT);
            }
            if (submission && "weba".equals(extension) && "video/webm".equals(detected) && matches(claimed, WEBM)) {
                validateResponse("audio/webm", responses);
                return convert(part, name.substring(0, dot), false, AUDIO_LIMIT);
            }
            if ("m4a".equals(extension) && MP4.contains(detected) && matches(claimed, MP4)) {
                enforceSize(part.getSize(), AUDIO_LIMIT);
                try (var input = new BufferedInputStream(part.getInputStream())) {
                    if (!Mp4Tracks.isAudioOnly(input, part.getSize())) throw unsupported();
                }
                detected = "audio/mp4";
                claimed = "audio/mp4";
            }
            if ("mp4".equals(extension) && (MP4.contains(detected) || "video/quicktime".equals(detected))
                    && matches(claimed, QUICKTIME)) {
                enforceSize(part.getSize(), VIDEO_LIMIT);
                try (var input = new BufferedInputStream(part.getInputStream())) {
                    if (!Mp4Tracks.hasVideo(input, part.getSize())) throw unsupported();
                }
                detected = "video/mp4";
                claimed = "video/mp4";
            }

            Kind kind = TYPES.get(detected);
            if (kind == null || !kind.extensions().contains(extension) || !matches(claimed, Set.of(detected))) {
                throw unsupported();
            }
            enforceSize(part.getSize(), kind.limit());
            if ("PROFILE_ASSET".equals(purpose) && !detected.startsWith("image/")) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PROFILE_FILE", "Ảnh hồ sơ phải là tệp ảnh.");
            }
            if (submission) validateResponse(detected, responses);
            return new Prepared(name, extension, detected, part.getSize(), kind.limit(), part, null);
        } catch (IOException failure) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "STORAGE_UNAVAILABLE",
                    "Tệp/kho tạm không khả dụng. Giữ nội dung nháp và thử lại sau.");
        }
    }

    private Prepared convert(MultipartFile part, String basename, boolean video, long limit) throws IOException {
        enforceSize(part.getSize(), limit);
        var converted = converter.convert(part, video, limit);
        String extension = video ? "mp4" : "m4a";
        String mime = video ? "video/mp4" : "audio/mp4";
        try {
            return new Prepared(basename + "." + extension, extension, mime, Files.size(converted.output()), limit, part, converted);
        } catch (IOException | RuntimeException failure) {
            converted.close();
            throw failure;
        }
    }

    private static boolean matches(String claimed, Set<String> expected) {
        return OCTET_STREAM.equals(claimed) || expected.contains(claimed);
    }

    private static void enforceSize(long size, long limit) {
        if (size > limit) {
            throw new ApiException(HttpStatus.CONTENT_TOO_LARGE, "FILE_TOO_LARGE", "Tệp vượt quá giới hạn cho định dạng này.");
        }
    }

    private static void validateResponse(String mime, Set<String> responses) {
        if (!responses.contains(FileService.responseType(mime))) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "RESPONSE_TYPE_NOT_ALLOWED",
                    "Loại tệp này không nằm trong yêu cầu của bài. Chọn ảnh, âm thanh hoặc video cô cho phép.");
        }
    }

    private String detect(MultipartFile part, String extension) throws IOException {
        try (var input = new BufferedInputStream(part.getInputStream())) {
            String mime = normalizeMime(tika.detect(input));
            // Tika can identify just the Matroska container. Verify the EBML DocType for WebM.
            if (Set.of("webm", "weba").contains(extension)) {
                try (var header = part.getInputStream()) {
                    if (webmHeader(header.readNBytes(4096))) return "video/webm";
                }
            }
            return mime;
        }
    }

    private static String normalizeMime(String mime) {
        String normalized = mime.strip().toLowerCase(Locale.ROOT);
        return switch (normalized) {
            case "audio/wav", "audio/x-wav", "audio/wave" -> "audio/vnd.wave";
            case "audio/m4a", "audio/x-m4a" -> "audio/mp4";
            case "application/x-quicktime", "video/x-quicktime" -> "video/quicktime";
            case "application/ogg" -> "audio/ogg";
            default -> normalized;
        };
    }

    private static boolean webmHeader(byte[] bytes) {
        if (bytes.length < 8 || (bytes[0] & 255) != 0x1a || (bytes[1] & 255) != 0x45
                || (bytes[2] & 255) != 0xdf || (bytes[3] & 255) != 0xa3) return false;
        int[] offset = {4};
        long length = ebmlNumber(bytes, offset, true);
        if (length < 0 || length > bytes.length - offset[0]) return false;
        int end = offset[0] + (int) length;
        while (offset[0] < end) {
            long identifier = ebmlNumber(bytes, offset, false), size = ebmlNumber(bytes, offset, true);
            if (identifier < 0 || size < 0 || size > end - offset[0]) return false;
            if (identifier == 0x4282) {
                return size == 4 && bytes[offset[0]] == 'w' && bytes[offset[0] + 1] == 'e'
                        && bytes[offset[0] + 2] == 'b' && bytes[offset[0] + 3] == 'm';
            }
            offset[0] += (int) size;
        }
        return false;
    }

    private static long ebmlNumber(byte[] bytes, int[] offset, boolean size) {
        if (offset[0] >= bytes.length) return -1;
        int first = bytes[offset[0]] & 255, mask = 0x80, length = 1;
        while (length <= 8 && (first & mask) == 0) { length++; mask >>= 1; }
        if (length > 8 || (!size && length > 4) || offset[0] + length > bytes.length) return -1;
        long value = size ? first & (mask - 1) : first;
        for (int i = 1; i < length; i++) value = (value << 8) | (bytes[offset[0] + i] & 255);
        offset[0] += length;
        return value;
    }

    private static ApiException unsupported() {
        return new ApiException(HttpStatus.BAD_REQUEST, "UNSUPPORTED_FILE_TYPE",
                "Định dạng/nội dung tệp không khớp. Dùng ảnh, PDF, MP3/WAV/OGG/M4A, MP4 hoặc WebM. Bài nộp cũng nhận video MOV.");
    }

    record Prepared(String name, String extension, String mime, long size, long limit, MultipartFile part,
                    SubmissionMediaConverter.Converted converted) implements AutoCloseable {
        InputStream open() throws IOException {
            return converted == null ? part.getInputStream() : Files.newInputStream(converted.output());
        }

        @Override public void close() {
            if (converted != null) converted.close();
        }
    }
}
