package com.tinyclass.storage;

import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashSet;
import java.util.Set;

/** Reads the track handlers from an ISO Base Media File Format container. */
final class Mp4Tracks {
    private static final int MOOV = 0x6d6f6f76;
    private static final int TRAK = 0x7472616b;
    private static final int MDIA = 0x6d646961;
    private static final int HDLR = 0x68646c72;
    private static final int SOUND = 0x736f756e;
    private static final int VIDEO = 0x76696465;

    private Mp4Tracks() {}

    static boolean isAudioOnly(InputStream source, long size) throws IOException {
        var tracks = handlers(source, size);
        return tracks.contains(SOUND) && !tracks.contains(VIDEO);
    }

    static boolean hasVideo(InputStream source, long size) throws IOException {
        return handlers(source, size).contains(VIDEO);
    }

    private static Set<Integer> handlers(InputStream source, long size) throws IOException {
        try {
            var tracks = new HashSet<Integer>();
            readTracks(new DataInputStream(source), size, MOOV, tracks);
            return tracks;
        } catch (EOFException invalid) {
            return Set.of();
        }
    }

    private static void readTracks(DataInputStream input, long remaining, int expected, Set<Integer> tracks)
            throws IOException {
        while (remaining >= 8) {
            long length = Integer.toUnsignedLong(input.readInt());
            int type = input.readInt();
            int header = 8;
            if (length == 1) {
                length = input.readLong();
                header = 16;
            } else if (length == 0) {
                length = remaining;
            }
            if (length < header || length > remaining) throw new EOFException("Invalid MP4 box size");
            long content = length - header;
            if (type != expected) {
                input.skipNBytes(content);
            } else if (type == HDLR) {
                if (content < 12) throw new EOFException("Truncated MP4 handler");
                input.skipNBytes(8);
                tracks.add(input.readInt());
                input.skipNBytes(content - 12);
            } else {
                int child = switch (type) {
                    case MOOV -> TRAK;
                    case TRAK -> MDIA;
                    default -> HDLR;
                };
                readTracks(input, content, child, tracks);
            }
            remaining -= length;
        }
        if (remaining != 0) throw new EOFException("Truncated MP4 box");
    }
}
