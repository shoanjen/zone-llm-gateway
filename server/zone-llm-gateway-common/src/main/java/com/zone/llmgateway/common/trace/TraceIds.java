package com.zone.llmgateway.common.trace;

import java.math.BigInteger;
import java.security.SecureRandom;

/**
 * ULID 生成器：26 位大写 Crockford Base32（48-bit 时间戳 + 80-bit 随机数）。
 * 每请求一个 trace_id，贯穿响应头 → 日志 MDC → 错误体 → 请求日志。
 */
public final class TraceIds {

    private static final char[] ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ".toCharArray();
    private static final BigInteger MASK_5 = BigInteger.valueOf(0x1F);
    private static final SecureRandom RANDOM = new SecureRandom();

    private TraceIds() {
    }

    public static String next() {
        long ts = System.currentTimeMillis() & 0xFFFFFFFFFFFFL;
        byte[] rnd = new byte[10];
        RANDOM.nextBytes(rnd);

        byte[] bytes = new byte[16];
        bytes[0] = (byte) (ts >>> 40);
        bytes[1] = (byte) (ts >>> 32);
        bytes[2] = (byte) (ts >>> 24);
        bytes[3] = (byte) (ts >>> 16);
        bytes[4] = (byte) (ts >>> 8);
        bytes[5] = (byte) ts;
        System.arraycopy(rnd, 0, bytes, 6, 10);

        BigInteger value = new BigInteger(1, bytes);
        char[] out = new char[26];
        for (int i = 0; i < 26; i++) {
            int shift = (25 - i) * 5;
            out[i] = ALPHABET[value.shiftRight(shift).and(MASK_5).intValue()];
        }
        return new String(out);
    }
}
