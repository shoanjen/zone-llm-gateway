package com.zone.llmgateway.common.trace;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TraceIdsTest {

    private static final String ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ";

    @Test
    void next_shouldReturn26CharCrockfordBase32() {
        String id = TraceIds.next();
        assertEquals(26, id.length());
        for (char c : id.toCharArray()) {
            assertTrue(ALPHABET.indexOf(c) >= 0, "非 Crockford 字符: " + c);
        }
    }

    @Test
    void next_shouldBeUniqueUnderBurst() {
        Set<String> ids = new HashSet<>();
        for (int i = 0; i < 10_000; i++) {
            assertTrue(ids.add(TraceIds.next()), "出现重复 trace_id");
        }
    }
}
