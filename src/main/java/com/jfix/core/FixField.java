package com.jfix.core;

import static java.lang.annotation.ElementType.FIELD;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import java.lang.annotation.Retention;
import java.lang.annotation.Target;

/**
 * Marks a message body field for (de)serialization, keyed by FIX tag number.
 *
 * The FIX counterpart of {@code @SerializableField} in the OpenRealm SDK. There
 * the {@code order} drives the byte offset of a fixed binary layout; here the
 * {@code tag} IS the wire key, so fields are self-describing and order-tolerant.
 */
@Retention(RUNTIME)
@Target({ FIELD })
public @interface FixField {
    int tag();

    boolean required() default false;
}
