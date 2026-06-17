package com.jfix.core;

import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.jfix.protocol.Fix;

import lombok.extern.slf4j.Slf4j;

/**
 * Encodes/decodes FIX messages to and from the wire — the FIX counterpart of
 * IOService in the OpenRealm SDK.
 *
 * Like IOService it reflects over annotated fields once at startup
 * ({@link #initialize()}) and caches the mappings. The differences are entirely
 * the FIX wire format: values are ASCII tag=value pairs delimited by SOH, the
 * frame carries a computed BodyLength (tag 9) and CheckSum (tag 10) rather than
 * a binary length header, and fields are keyed by tag number so they are
 * self-describing rather than positional.
 */
@Slf4j
public final class FixCodec {

    private static final Map<Class<? extends FixMessage>, FixFieldMapping[]> ENCODE_ORDER = new HashMap<>();
    private static final Map<Class<? extends FixMessage>, Map<Integer, FixFieldMapping>> DECODE_INDEX = new HashMap<>();

    private FixCodec() {
    }

    /** Reflect over every @FixField in every message class and cache the bindings. */
    public static synchronized void initialize() {
        if (!ENCODE_ORDER.isEmpty()) {
            return;
        }
        FixMessageRegistry.initialize();
        final Set<Class<? extends FixMessage>> messages =
                FixMessageRegistry.CLASSPATH_SCANNER.getSubTypesOf(FixMessage.class);
        for (Class<? extends FixMessage> clazz : messages) {
            final List<FixFieldMapping> mappings = new ArrayList<>();
            for (Field field : clazz.getDeclaredFields()) {
                final FixField annotation = field.getAnnotation(FixField.class);
                if (annotation == null) {
                    continue;
                }
                field.setAccessible(true);
                mappings.add(FixFieldMapping.builder()
                        .tag(annotation.tag())
                        .required(annotation.required())
                        .field(field)
                        .build());
            }
            mappings.sort(Comparator.comparingInt(FixFieldMapping::getTag));
            ENCODE_ORDER.put(clazz, mappings.toArray(new FixFieldMapping[0]));
            final Map<Integer, FixFieldMapping> index = new HashMap<>();
            for (FixFieldMapping mapping : mappings) {
                index.put(mapping.getTag(), mapping);
            }
            DECODE_INDEX.put(clazz, index);
        }
        log.info("[FIX] Codec mapped {} message types", ENCODE_ORDER.size());
    }

    public static byte[] encode(FixMessage message) {
        final String msgType = FixMessageRegistry.getMsgType(message.getClass());
        if (msgType == null) {
            throw new IllegalStateException("No @FixMessageType for " + message.getClass());
        }

        final StringBuilder body = new StringBuilder();
        appendField(body, Fix.TAG_MSG_TYPE, msgType);
        appendField(body, Fix.TAG_SENDER_COMP_ID, message.getSenderCompId());
        appendField(body, Fix.TAG_TARGET_COMP_ID, message.getTargetCompId());
        appendField(body, Fix.TAG_MSG_SEQ_NUM, Integer.toString(message.getMsgSeqNum()));
        appendField(body, Fix.TAG_SENDING_TIME, message.getSendingTime());
        if (message.isPossDup()) {
            appendField(body, Fix.TAG_POSS_DUP_FLAG, "Y");
        }

        final FixFieldMapping[] mappings = ENCODE_ORDER.getOrDefault(message.getClass(), new FixFieldMapping[0]);
        for (FixFieldMapping mapping : mappings) {
            final String wire = toWire(readField(mapping.getField(), message));
            if (wire != null) {
                appendField(body, mapping.getTag(), wire);
            }
        }

        // BodyLength (9) counts every byte after the SOH that terminates tag 9,
        // up to and including the SOH before tag 10. Since the body is ASCII,
        // character count equals byte count.
        final byte[] bodyBytes = body.toString().getBytes(StandardCharsets.US_ASCII);
        final String head = Fix.TAG_BEGIN_STRING + "=" + message.getBeginString() + Fix.SOH
                + Fix.TAG_BODY_LENGTH + "=" + bodyBytes.length + Fix.SOH;
        final byte[] headBytes = head.getBytes(StandardCharsets.US_ASCII);

        final byte[] prefix = concat(headBytes, bodyBytes);
        // CheckSum (10): simple sum of every byte through the SOH before tag 10,
        // modulo 256, rendered as a fixed 3-digit value.
        final String checksum = checksum(prefix);
        final byte[] trailer = (Fix.TAG_CHECK_SUM + "=" + checksum + Fix.SOH).getBytes(StandardCharsets.US_ASCII);
        return concat(prefix, trailer);
    }

    public static FixMessage decode(byte[] raw) {
        final Map<Integer, String> firstByTag = new LinkedHashMap<>();
        parseFields(raw, firstByTag);

        final String msgType = firstByTag.get(Fix.TAG_MSG_TYPE);
        if (msgType == null) {
            log.warn("[FIX] Dropping frame with no MsgType: {}", Fix.pretty(raw));
            return null;
        }
        final Class<? extends FixMessage> clazz = FixMessageRegistry.classForMsgType(msgType);
        if (clazz == null) {
            log.warn("[FIX] Unknown MsgType '{}' — frame: {}", msgType, Fix.pretty(raw));
            return null;
        }

        try {
            final FixMessage message = clazz.getDeclaredConstructor().newInstance();
            message.setBeginString(firstByTag.getOrDefault(Fix.TAG_BEGIN_STRING, Fix.BEGIN_STRING));
            message.setSenderCompId(firstByTag.get(Fix.TAG_SENDER_COMP_ID));
            message.setTargetCompId(firstByTag.get(Fix.TAG_TARGET_COMP_ID));
            message.setSendingTime(firstByTag.get(Fix.TAG_SENDING_TIME));
            message.setPossDup("Y".equals(firstByTag.get(Fix.TAG_POSS_DUP_FLAG)));
            final String seq = firstByTag.get(Fix.TAG_MSG_SEQ_NUM);
            if (seq != null) {
                message.setMsgSeqNum(Integer.parseInt(seq.trim()));
            }

            final Map<Integer, FixFieldMapping> index = DECODE_INDEX.getOrDefault(clazz, Map.of());
            for (Map.Entry<Integer, String> entry : firstByTag.entrySet()) {
                final FixFieldMapping mapping = index.get(entry.getKey());
                if (mapping != null) {
                    setField(mapping.getField(), message, entry.getValue());
                }
            }
            return message;
        } catch (Exception e) {
            log.error("[FIX] Failed to decode {} — frame {}. Reason: {}", clazz.getSimpleName(), Fix.pretty(raw),
                    e.getMessage());
            return null;
        }
    }

    private static void parseFields(byte[] raw, Map<Integer, String> firstByTag) {
        final String text = new String(raw, StandardCharsets.US_ASCII);
        int start = 0;
        while (start < text.length()) {
            int end = text.indexOf(Fix.SOH, start);
            if (end < 0) {
                end = text.length();
            }
            final String token = text.substring(start, end);
            final int eq = token.indexOf('=');
            if (eq > 0) {
                try {
                    final int tag = Integer.parseInt(token.substring(0, eq));
                    final String value = token.substring(eq + 1);
                    // First occurrence wins; repeating groups are out of scope for this demo.
                    firstByTag.putIfAbsent(tag, value);
                } catch (NumberFormatException ignored) {
                    // Skip malformed token.
                }
            }
            start = end + 1;
        }
    }

    private static void appendField(StringBuilder builder, int tag, String value) {
        if (value == null) {
            return;
        }
        builder.append(tag).append('=').append(value).append(Fix.SOH);
    }

    private static Object readField(Field field, FixMessage message) {
        try {
            return field.get(message);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException("Cannot read " + field, e);
        }
    }

    private static void setField(Field field, FixMessage message, String value) {
        try {
            field.set(message, fromWire(value, field.getType()));
        } catch (IllegalAccessException e) {
            throw new IllegalStateException("Cannot set " + field, e);
        }
    }

    private static String toWire(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Character c) {
            return c == '\0' ? null : c.toString();
        }
        if (value instanceof Boolean b) {
            return b ? "Y" : "N";
        }
        return value.toString();
    }

    private static Object fromWire(String value, Class<?> type) {
        if (type == String.class) {
            return value;
        }
        if (type == int.class || type == Integer.class) {
            return Integer.parseInt(value.trim());
        }
        if (type == long.class || type == Long.class) {
            return Long.parseLong(value.trim());
        }
        if (type == double.class || type == Double.class) {
            return Double.parseDouble(value.trim());
        }
        if (type == char.class || type == Character.class) {
            return value.isEmpty() ? '\0' : value.charAt(0);
        }
        if (type == boolean.class || type == Boolean.class) {
            return "Y".equals(value);
        }
        throw new IllegalArgumentException("Unsupported FIX field type " + type);
    }

    private static String checksum(byte[] data) {
        int sum = 0;
        for (byte b : data) {
            sum += (b & 0xFF);
        }
        return String.format("%03d", sum % 256);
    }

    private static byte[] concat(byte[] a, byte[] b) {
        final ByteArrayOutputStream out = new ByteArrayOutputStream(a.length + b.length);
        out.writeBytes(a);
        out.writeBytes(b);
        return out.toByteArray();
    }
}
