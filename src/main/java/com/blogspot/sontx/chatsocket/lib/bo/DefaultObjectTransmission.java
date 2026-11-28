package com.blogspot.sontx.chatsocket.lib.bo;

import java.io.IOException;
import java.nio.ByteBuffer;

/**
 * Object communicating based on bytes stream.
 *
 * <p>Each message is sent as a frame: a 4-byte big-endian length prefix followed by exactly
 * that many payload bytes. Without the prefix a single read could truncate messages larger
 * than the read buffer, or merge two consecutive messages into one.</p>
 */
public final class DefaultObjectTransmission implements ObjectTransmission {
    /** Size of the length prefix, in bytes. */
    private static final int LENGTH_PREFIX_SIZE = Integer.BYTES;
    /** Upper bound of a single frame, guarding against corrupted length prefixes. */
    private static final int MAX_FRAME_SIZE = 64 * 1024 * 1024;

    private final ObjectAdapter objectAdapter;
    private final ByteTransmission byteTransmission;

    public DefaultObjectTransmission(ObjectAdapter objectAdapter, ByteTransmission byteTransmission) {
        this.objectAdapter = objectAdapter;
        this.byteTransmission = byteTransmission;
    }

    @Override
    public void sendObject(Object obj) throws IOException {
        byte[] payload = objectAdapter.objectToBytes(obj);
        if (payload == null) {
            throw new IOException("Cannot serialize object of type "
                    + (obj == null ? "null" : obj.getClass().getName()));
        }
        byteTransmission.sendBytes(ByteBuffer
                .allocate(LENGTH_PREFIX_SIZE + payload.length)
                .putInt(payload.length)
                .put(payload)
                .array());
    }

    @Override
    public Object receiveObject() throws IOException {
        byte[] header = readFully(LENGTH_PREFIX_SIZE, true);
        if (header == null) {
            // Clean end of stream: not a single byte of a new frame was available.
            return null;
        }

        int length = ByteBuffer.wrap(header).getInt();
        if (length < 0 || length > MAX_FRAME_SIZE) {
            throw new IOException("Invalid frame length: " + length);
        }
        return objectAdapter.bytesToObject(readFully(length, false));
    }

    /**
     * Reads exactly {@code length} bytes.
     *
     * @param allowEofOnFirstRead {@code true} to return {@code null} instead of throwing when the
     *                            stream ends before the very first byte
     * @return the bytes read, or {@code null} for a clean end of stream
     */
    private byte[] readFully(int length, boolean allowEofOnFirstRead) throws IOException {
        byte[] buffer = new byte[length];
        int total = 0;
        while (total < length) {
            int read = byteTransmission.receiveBytes(buffer, total, length - total);
            if (read <= 0) {
                if (allowEofOnFirstRead && total == 0) {
                    return null;
                }
                throw new IOException("Stream closed after " + total + " of " + length + " bytes of a frame");
            }
            total += read;
        }
        return buffer;
    }

    @Override
    public void close() throws IOException {
        byteTransmission.close();
    }
}
