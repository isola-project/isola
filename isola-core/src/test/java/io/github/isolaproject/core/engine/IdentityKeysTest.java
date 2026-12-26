// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;

class IdentityKeysTest {

    private static final String IDENTITY = "alice@example.com";
    private static final int HEX_LENGTH = 32;

    @Test
    void sameKeyAndValueGiveTheSameHexKey() {
        byte[] key = IdentityKeys.randomKey();

        String first = new IdentityKeys(key).of("identity", IDENTITY);

        assertEquals(first, new IdentityKeys(key).of("identity", IDENTITY));
        assertEquals(HEX_LENGTH, first.length());
        assertFalse(first.contains("alice"));
    }

    @Test
    void kindsAndKeysSeparateTheOutput() {
        IdentityKeys keys = new IdentityKeys(IdentityKeys.randomKey());

        assertNotEquals(keys.of("identity", IDENTITY), keys.of("ip", IDENTITY));
        assertNotEquals(keys.of("identity", IDENTITY), new IdentityKeys(IdentityKeys.randomKey()).of("identity", IDENTITY));
    }

    @Test
    void outputIsTheFirst128BitsOfHmacSha256OverKindSeparatorAndValue() throws Exception {
        byte[] key = new byte[IdentityKeys.MIN_KEY_BYTES];
        Arrays.fill(key, (byte) 0x0b);
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key, "HmacSHA256"));
        byte[] expected = mac.doFinal("ip\u0000203.0.113.7".getBytes(StandardCharsets.UTF_8));

        assertEquals(HexFormat.of().formatHex(expected, 0, HEX_LENGTH / 2),
                new IdentityKeys(key).of("ip", "203.0.113.7"));
    }

    @Test
    void rejectsShortKeys() {
        assertThrows(IllegalArgumentException.class, () -> new IdentityKeys(new byte[IdentityKeys.MIN_KEY_BYTES - 1]));
    }
}
