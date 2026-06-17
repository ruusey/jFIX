package com.jfix.core;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a static handler method for an inbound message type.
 *
 * The FIX counterpart of {@code @PacketHandlerServer}. Methods must be static
 * with the signature {@code (FixEngine, FixMessage)} and are bound to a MsgType
 * at startup via MethodHandles, exactly like the game server's reflection
 * dispatch registry.
 */
@Target({ ElementType.METHOD })
@Retention(RetentionPolicy.RUNTIME)
public @interface FixHandler {
    Class<? extends FixMessage> value();
}
