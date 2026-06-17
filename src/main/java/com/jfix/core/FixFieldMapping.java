package com.jfix.core;

import java.lang.reflect.Field;

import lombok.Builder;
import lombok.Data;

/**
 * One resolved {@code @FixField} binding: which reflective field holds the
 * value and which FIX tag it maps to. The FIX counterpart of
 * PacketMappingInformation in the OpenRealm IOService.
 */
@Data
@Builder
public class FixFieldMapping {
    private final int tag;
    private final boolean required;
    private final Field field;
}
