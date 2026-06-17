package com.jfix.core;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import org.reflections.Reflections;
import org.reflections.scanners.Scanners;

import lombok.extern.slf4j.Slf4j;

/**
 * Bidirectional MsgType &lt;-&gt; class registry, built by scanning the classpath
 * for {@code @FixMessageType}. The FIX counterpart of PacketType, with a String
 * MsgType key instead of a packet-id byte.
 */
@Slf4j
public final class FixMessageRegistry {
    public static final Reflections CLASSPATH_SCANNER =
            new Reflections("com.jfix", Scanners.SubTypes, Scanners.TypesAnnotated, Scanners.MethodsAnnotated);

    private static final Map<String, Class<? extends FixMessage>> BY_MSG_TYPE = new HashMap<>();
    private static final Map<Class<? extends FixMessage>, String> BY_CLASS = new HashMap<>();

    private FixMessageRegistry() {
    }

    @SuppressWarnings("unchecked")
    public static synchronized void initialize() {
        if (!BY_MSG_TYPE.isEmpty()) {
            return;
        }
        final Set<Class<? extends FixMessage>> messages = CLASSPATH_SCANNER.getSubTypesOf(FixMessage.class);
        for (Class<? extends FixMessage> clazz : messages) {
            final FixMessageType marker = clazz.getAnnotation(FixMessageType.class);
            if (marker == null) {
                continue;
            }
            final String msgType = marker.value();
            final Class<? extends FixMessage> existing = BY_MSG_TYPE.get(msgType);
            if (existing != null) {
                log.error("[FIX] Duplicate MsgType {} on {} and {}", msgType, existing, clazz);
                continue;
            }
            BY_MSG_TYPE.put(msgType, clazz);
            BY_CLASS.put(clazz, msgType);
            log.info("[FIX] Mapped MsgType {} -> {}", msgType, clazz.getSimpleName());
        }
    }

    public static Class<? extends FixMessage> classForMsgType(String msgType) {
        return BY_MSG_TYPE.get(msgType);
    }

    public static String getMsgType(Class<? extends FixMessage> clazz) {
        return BY_CLASS.get(clazz);
    }
}
