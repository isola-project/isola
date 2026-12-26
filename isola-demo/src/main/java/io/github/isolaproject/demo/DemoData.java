// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.demo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The demo's fixed, deterministic data: customers, their accounts and a product catalog. Public so
 * that {@code isola-bench} can drive realistic users without parsing responses.
 *
 * <p>Passwords are derived from the username and stored unencoded. This is a demo, not an example
 * of how to store credentials.
 */
public final class DemoData {

    /** Number of customers: {@code user001} to {@code user200}. */
    public static final int CUSTOMERS = 200;

    /** Number of products, with IDs 1 to 5,000. */
    public static final int PRODUCTS = 5_000;

    /** ID of the first account; accounts are numbered consecutively. */
    public static final long FIRST_ACCOUNT_ID = 10_000;

    /** Accounts per customer cycle through 1, 2 and 3. */
    public static final int MAX_ACCOUNTS_PER_CUSTOMER = 3;

    /** Transactions per page. */
    public static final int TRANSACTIONS_PER_PAGE = 20;

    /** Pages of transactions per account. */
    public static final int TRANSACTION_PAGES = 10;

    /** Products per catalog page. */
    public static final int PRODUCTS_PER_PAGE = 50;

    private static final String USERNAME_FORMAT = "user%03d";
    private static final String PASSWORD_PREFIX = "pw-";

    private static final List<String> CUSTOMER_NAMES;
    private static final Map<String, List<Long>> ACCOUNTS;
    private static final Map<Long, String> OWNERS;

    static {
        List<String> names = new ArrayList<>(CUSTOMERS);
        Map<String, List<Long>> accounts = new HashMap<>();
        Map<Long, String> owners = new HashMap<>();
        long next = FIRST_ACCOUNT_ID;
        for (int i = 1; i <= CUSTOMERS; i++) {
            String name = USERNAME_FORMAT.formatted(i);
            names.add(name);
            List<Long> owned = new ArrayList<>();
            for (int k = 0; k <= i % MAX_ACCOUNTS_PER_CUSTOMER; k++) {
                owned.add(next);
                owners.put(next, name);
                next++;
            }
            accounts.put(name, List.copyOf(owned));
        }
        CUSTOMER_NAMES = List.copyOf(names);
        ACCOUNTS = Collections.unmodifiableMap(accounts);
        OWNERS = Collections.unmodifiableMap(owners);
    }

    private DemoData() {
    }

    /**
     * All customer usernames.
     *
     * @return {@code user001} to {@code user200}
     */
    public static List<String> customers() {
        return CUSTOMER_NAMES;
    }

    /**
     * The demo password of a customer.
     *
     * @param username the customer
     * @return the password
     */
    public static String password(String username) {
        return PASSWORD_PREFIX + username;
    }

    /**
     * Accounts owned by a customer.
     *
     * @param username the customer
     * @return account IDs, empty for unknown users
     */
    public static List<Long> accountsOf(String username) {
        return ACCOUNTS.getOrDefault(username, List.of());
    }

    /**
     * Owner of an account.
     *
     * @param accountId the account
     * @return the owner's username, or {@code null} if the account does not exist
     */
    public static String ownerOf(long accountId) {
        return OWNERS.get(accountId);
    }

    /**
     * Highest account ID in use.
     *
     * @return the last account ID
     */
    public static long lastAccountId() {
        return FIRST_ACCOUNT_ID + OWNERS.size() - 1;
    }
}
