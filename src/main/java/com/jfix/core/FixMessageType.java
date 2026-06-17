package com.jfix.core;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import java.lang.annotation.Retention;
import java.lang.annotation.Target;

/**
 * Binds a message class to its FIX MsgType (tag 35) value.
 *
 * The FIX counterpart of {@code @PacketId} — a String MsgType ("A", "D", "8"…)
 * replaces the single packet-id byte, giving the protocol a far larger and
 * human-readable type space.
 */
@Retention(RUNTIME)
@Target({ TYPE })
public @interface FixMessageType {
    String value();
}
