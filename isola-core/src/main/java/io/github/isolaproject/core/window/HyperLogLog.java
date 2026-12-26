// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.window;

import java.util.Arrays;

/**
 * HyperLogLog cardinality sketch (Flajolet et al., 2007) over 64-bit hashes, with linear counting
 * for small cardinalities. Uses {@code 2^precision} one-byte registers; the relative standard
 * error is about {@code 1.04 / sqrt(2^precision)}. With 64-bit hashes no large-range correction
 * is needed.
 *
 * <p>Not thread-safe.
 */
public final class HyperLogLog {

    /** Smallest supported precision (16 registers). */
    public static final int MIN_PRECISION = 4;

    /** Largest supported precision (65,536 registers). */
    public static final int MAX_PRECISION = 16;

    private static final int REGISTERS_16 = 16;
    private static final int REGISTERS_32 = 32;
    private static final int REGISTERS_64 = 64;
    private static final double ALPHA_16 = 0.673;
    private static final double ALPHA_32 = 0.697;
    private static final double ALPHA_64 = 0.709;
    private static final double ALPHA_LARGE_NUMERATOR = 0.7213;
    private static final double ALPHA_LARGE_CORRECTION = 1.079;

    /** Below {@code 2.5 * registers} the raw estimate is biased and linear counting is used. */
    private static final double LINEAR_COUNTING_LIMIT = 2.5;

    private final int precision;
    private final byte[] registers;

    /**
     * Creates an empty sketch.
     *
     * @param precision number of index bits, from {@link #MIN_PRECISION} to {@link #MAX_PRECISION}
     */
    public HyperLogLog(int precision) {
        this.precision = requireValidPrecision(precision);
        registers = new byte[1 << precision];
    }

    /**
     * Validates a precision.
     *
     * @param precision number of index bits
     * @return {@code precision}
     */
    static int requireValidPrecision(int precision) {
        if (precision < MIN_PRECISION || precision > MAX_PRECISION) {
            throw new IllegalArgumentException("precision must be between " + MIN_PRECISION + " and "
                    + MAX_PRECISION + ": " + precision);
        }
        return precision;
    }

    /**
     * Number of index bits.
     *
     * @return the precision
     */
    public int precision() {
        return precision;
    }

    /**
     * Adds a string item.
     *
     * @param item the item; equal strings count once
     */
    public void add(String item) {
        addHash(Hash64.of(item));
    }

    /**
     * Adds an item by its 64-bit hash. The hash must be well mixed (every bit equally likely).
     *
     * @param hash the item's hash
     */
    public void addHash(long hash) {
        int index = (int) (hash >>> (Long.SIZE - precision));
        // A guard bit below the remaining hash bits caps the rank at 64 - precision + 1.
        long remaining = (hash << precision) | (1L << (precision - 1));
        int rank = Long.numberOfLeadingZeros(remaining) + 1;
        if (rank > registers[index]) {
            registers[index] = (byte) rank;
        }
    }

    /**
     * Estimates the number of distinct items added.
     *
     * @return the estimate, zero for an empty sketch
     */
    public long estimate() {
        return estimate(registers);
    }

    /** Resets the sketch to empty. */
    public void clear() {
        Arrays.fill(registers, (byte) 0);
    }

    /**
     * Merges this sketch into a register array of the same size, keeping the maximum of each
     * register, so the target then estimates the union.
     *
     * @param target registers of a sketch with the same precision
     */
    void mergeInto(byte[] target) {
        for (int i = 0; i < registers.length; i++) {
            if (registers[i] > target[i]) {
                target[i] = registers[i];
            }
        }
    }

    /**
     * Estimates the cardinality from a register array.
     *
     * @param registers {@code 2^precision} registers
     * @return the estimate
     */
    static long estimate(byte[] registers) {
        int count = registers.length;
        double harmonicSum = 0.0;
        int zeros = 0;
        for (byte register : registers) {
            harmonicSum += Math.scalb(1.0, -register);
            if (register == 0) {
                zeros++;
            }
        }
        double raw = alpha(count) * count * count / harmonicSum;
        if (raw <= LINEAR_COUNTING_LIMIT * count && zeros > 0) {
            return Math.round(count * Math.log((double) count / zeros));
        }
        return Math.round(raw);
    }

    private static double alpha(int registerCount) {
        return switch (registerCount) {
            case REGISTERS_16 -> ALPHA_16;
            case REGISTERS_32 -> ALPHA_32;
            case REGISTERS_64 -> ALPHA_64;
            default -> ALPHA_LARGE_NUMERATOR / (1.0 + ALPHA_LARGE_CORRECTION / registerCount);
        };
    }
}
