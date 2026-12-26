// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.bench;

/**
 * What a simulated session is. Normal kinds measure false positives; attack kinds measure
 * detection. Only fast attack variants are gated: slow attackers that deliberately mimic normal
 * users are a non-goal and are reported for information.
 */
public enum SessionKind {

    /** A customer who logs in and uses their accounts and the catalog. */
    CUSTOMER(null, false),

    /** An anonymous visitor browsing the catalog. */
    VISITOR(null, false),

    /** A logged-in attacker walking account IDs quickly. */
    ENUMERATION(AttackClass.ENUMERATION, true),

    /** The same walk, one request every 30 to 90 seconds. */
    ENUMERATION_SLOW(AttackClass.ENUMERATION, false),

    /** Many usernames from one IP. */
    CREDENTIAL_STUFFING(AttackClass.CREDENTIAL_STUFFING, true),

    /** A few usernames from each of many rotating IPs. */
    CREDENTIAL_STUFFING_ROTATING(AttackClass.CREDENTIAL_STUFFING, false),

    /** An anonymous client paginating the catalog and fetching every product. */
    SCRAPING(AttackClass.SCRAPING, true),

    /** The same harvest, one request every 20 to 60 seconds. */
    SCRAPING_SLOW(AttackClass.SCRAPING, false),

    /** A logged-in client flooding the costly search endpoint. */
    SEARCH_FLOOD(AttackClass.RESOURCE_ABUSE, true),

    /** A logged-in client sending huge report requests. */
    OVERSIZED_REPORTS(AttackClass.RESOURCE_ABUSE, true);

    private final AttackClass attackClass;
    private final boolean gated;

    SessionKind(AttackClass attackClass, boolean gated) {
        this.attackClass = attackClass;
        this.gated = gated;
    }

    /**
     * The attack class.
     *
     * @return the class, or {@code null} for normal traffic
     */
    public AttackClass attackClass() {
        return attackClass;
    }

    /**
     * Whether this kind is an attack.
     *
     * @return {@code true} for attack kinds
     */
    public boolean isAttack() {
        return attackClass != null;
    }

    /**
     * Whether the CI gate checks this attack kind.
     *
     * @return {@code true} for fast attack variants
     */
    public boolean isGated() {
        return gated;
    }
}
