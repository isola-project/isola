// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.window;

/**
 * Fast, non-cryptographic 64-bit hash for sketch inputs: FNV-1a over the UTF-16 code units,
 * followed by the MurmurHash3 64-bit finalizer so every input bit affects every output bit, which
 * HyperLogLog needs. Sketches keep only register maxima, never the hashed values themselves.
 */
final class Hash64 {

    private static final long FNV_OFFSET_BASIS = 0xcbf29ce484222325L;
    private static final long FNV_PRIME = 0x100000001b3L;

    private static final int MIX_SHIFT = 33;
    private static final long MIX_MULTIPLIER_1 = 0xff51afd7ed558ccdL;
    private static final long MIX_MULTIPLIER_2 = 0xc4ceb9fe1a85ec53L;

    private Hash64() {
    }

    static long of(CharSequence value) {
        long hash = FNV_OFFSET_BASIS;
        for (int i = 0; i < value.length(); i++) {
            hash ^= value.charAt(i);
            hash *= FNV_PRIME;
        }
        return mix(hash);
    }

    /**
     * Keyed hash of a number, so stored values cannot be reversed by hashing candidate numbers
     * without the key. The key is secret per process; this protects in-memory state from casual
     * inspection, not from an attacker who can read the process's memory.
     */
    static long keyed(long value, long key) {
        return mix(mix(value ^ key) + key);
    }

    private static long mix(long value) {
        long k = value;
        k ^= k >>> MIX_SHIFT;
        k *= MIX_MULTIPLIER_1;
        k ^= k >>> MIX_SHIFT;
        k *= MIX_MULTIPLIER_2;
        k ^= k >>> MIX_SHIFT;
        return k;
    }
}
