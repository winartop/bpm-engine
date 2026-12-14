package com.bpmengine.utils;

import java.security.SecureRandom;
import java.util.UUID;

/**
 * RFC 9562 UUIDv7: 48-bit Unix millis followed by random bits. Time-ordered ids keep B-tree
 * inserts local, unlike random v4. PostgreSQL 16 has no uuidv7(), so ids are generated here.
 */
public final class UuidV7 {

    private static final SecureRandom RANDOM = new SecureRandom();

    private UuidV7() {
    }

    // shortcut: ids within the same millisecond are not monotonic; add a counter if strict ordering is needed
    public static UUID generate() {
        long msb = (System.currentTimeMillis() << 16) | 0x7000L | (RANDOM.nextInt() & 0x0FFFL);
        long lsb = (RANDOM.nextLong() & 0x3FFF_FFFF_FFFF_FFFFL) | 0x8000_0000_0000_0000L;
        return new UUID(msb, lsb);
    }
}
