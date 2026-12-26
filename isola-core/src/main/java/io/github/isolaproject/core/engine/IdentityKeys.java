// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.engine;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Turns identities and client IPs into HMAC-SHA256 keys, so the engine's state never holds them
 * in clear. Keys are the first 128 bits of the MAC, in hex. Thread-safe: each call works on a
 * clone of an initialized prototype.
 */
final class IdentityKeys {

    /** Minimum HMAC key length: the SHA-256 output size, as RFC 2104 recommends. */
    static final int MIN_KEY_BYTES = 32;

    private static final String ALGORITHM = "HmacSHA256";
    private static final int KEPT_BYTES = 16;
    private static final byte SEPARATOR = 0;

    private final Mac prototype;

    IdentityKeys(byte[] key) {
        if (key.length < MIN_KEY_BYTES) {
            throw new IllegalArgumentException("key must be at least " + MIN_KEY_BYTES + " bytes: " + key.length);
        }
        try {
            prototype = Mac.getInstance(ALGORITHM);
            prototype.init(new SecretKeySpec(key, ALGORITHM));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(ALGORITHM + " is not available", e);
        }
    }

    /**
     * A fresh random key, for state that lives only in this process.
     *
     * @return {@link #MIN_KEY_BYTES} random bytes
     */
    static byte[] randomKey() {
        byte[] key = new byte[MIN_KEY_BYTES];
        new SecureRandom().nextBytes(key);
        return key;
    }

    /**
     * The key of a value of some kind; different kinds never share keys.
     *
     * @param kind  for example {@code identity} or {@code ip}
     * @param value the clear value
     * @return 32 hex characters
     */
    String of(String kind, String value) {
        Mac mac = newMac();
        mac.update(kind.getBytes(StandardCharsets.UTF_8));
        mac.update(SEPARATOR);
        byte[] digest = mac.doFinal(value.getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(digest, 0, KEPT_BYTES);
    }

    private Mac newMac() {
        try {
            return (Mac) prototype.clone();
        } catch (CloneNotSupportedException e) {
            throw new IllegalStateException(ALGORITHM + " cannot be cloned", e);
        }
    }
}
