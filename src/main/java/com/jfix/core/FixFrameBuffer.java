package com.jfix.core;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import com.jfix.protocol.Fix;

import lombok.extern.slf4j.Slf4j;

/**
 * Reassembles whole FIX messages out of a TCP byte stream — the FIX counterpart
 * of the rolling {@code remoteBuffer} + {@code parsePackets()} loop in
 * ClientSession.
 *
 * The game protocol reads a 4-byte length from a fixed header offset. FIX has no
 * single length prefix: a frame's total size is derived from BodyLength (tag 9),
 * which counts the bytes between the SOH after tag 9 and the SOH before the
 * fixed 7-byte CheckSum trailer (tag 10). This class buffers partial reads and
 * yields one complete frame at a time.
 */
@Slf4j
public class FixFrameBuffer {
    private static final int INITIAL_CAPACITY = 8192;

    private byte[] buffer = new byte[INITIAL_CAPACITY];
    private int length = 0;

    public void append(byte[] data, int offset, int count) {
        ensureCapacity(this.length + count);
        System.arraycopy(data, offset, this.buffer, this.length, count);
        this.length += count;
    }

    /**
     * Extract the next complete frame, or null if more bytes are needed.
     * On a desynchronised stream (no BeginString at offset 0) the buffer is
     * resynced to the next "8=" or cleared.
     */
    public byte[] next() {
        if (this.length < 2) {
            return null;
        }
        if (!(this.buffer[0] == '8' && this.buffer[1] == '=')) {
            if (!resync()) {
                return null;
            }
        }

        final int firstSoh = indexOf(Fix.SOH, 0);
        if (firstSoh < 0) {
            return null;
        }
        final int secondSoh = indexOf(Fix.SOH, firstSoh + 1);
        if (secondSoh < 0) {
            return null;
        }

        final String bodyLengthField = new String(this.buffer, firstSoh + 1, secondSoh - (firstSoh + 1),
                StandardCharsets.US_ASCII);
        final int eq = bodyLengthField.indexOf('=');
        if (eq < 0 || !"9".equals(bodyLengthField.substring(0, eq).trim())) {
            log.warn("[FIX] Expected BodyLength after BeginString, saw '{}'", Fix.pretty(bodyLengthField));
            resync();
            return null;
        }

        final int bodyLength;
        try {
            bodyLength = Integer.parseInt(bodyLengthField.substring(eq + 1).trim());
        } catch (NumberFormatException e) {
            resync();
            return null;
        }

        final int bodyStart = secondSoh + 1;
        final int frameEnd = bodyStart + bodyLength + Fix.CHECKSUM_FIELD_LENGTH;
        if (this.length < frameEnd) {
            return null;
        }

        final byte[] frame = Arrays.copyOfRange(this.buffer, 0, frameEnd);
        System.arraycopy(this.buffer, frameEnd, this.buffer, 0, this.length - frameEnd);
        this.length -= frameEnd;
        return frame;
    }

    private boolean resync() {
        for (int i = 1; i + 1 < this.length; i++) {
            if (this.buffer[i] == '8' && this.buffer[i + 1] == '=') {
                System.arraycopy(this.buffer, i, this.buffer, 0, this.length - i);
                this.length -= i;
                return true;
            }
        }
        this.length = 0;
        return false;
    }

    private int indexOf(char target, int from) {
        for (int i = from; i < this.length; i++) {
            if (this.buffer[i] == target) {
                return i;
            }
        }
        return -1;
    }

    private void ensureCapacity(int needed) {
        if (needed <= this.buffer.length) {
            return;
        }
        int newCapacity = this.buffer.length * 2;
        while (newCapacity < needed) {
            newCapacity *= 2;
        }
        this.buffer = Arrays.copyOf(this.buffer, newCapacity);
    }
}
