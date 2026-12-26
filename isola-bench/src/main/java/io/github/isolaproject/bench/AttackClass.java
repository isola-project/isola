// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.bench;

/** The four behavioral attack classes Isola targets. */
public enum AttackClass {

    /** Object-ID enumeration (BOLA probing). */
    ENUMERATION,

    /** Credential stuffing and brute force. */
    CREDENTIAL_STUFFING,

    /** Scraping and bulk harvesting. */
    SCRAPING,

    /** Resource abuse: request floods and expensive requests. */
    RESOURCE_ABUSE
}
