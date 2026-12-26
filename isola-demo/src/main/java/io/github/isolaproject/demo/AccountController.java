// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.demo;

import java.security.Principal;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Customer accounts. Another customer's account answers 404, as a correct object-level
 * authorization check should; probing account IDs is what Isola must notice.
 */
@RestController
@RequestMapping("/api")
class AccountController {

    private static final long CENTS_PER_UNIT = 100;
    private static final int MAX_BALANCE_CENTS = 5_000_000;
    private static final int MAX_AMOUNT_CENTS = 50_000;
    private static final List<String> MERCHANTS =
            List.of("Grocer", "Rail", "Cafe", "Books", "Pharmacy", "Cinema", "Hardware", "Utilities");

    record Me(String username, List<Long> accounts) {
    }

    record Account(long id, String owner, long balanceCents, String currency) {
    }

    record Transaction(long id, String merchant, long amountCents) {
    }

    @GetMapping("/me")
    Me me(Principal principal) {
        return new Me(principal.getName(), DemoData.accountsOf(principal.getName()));
    }

    @GetMapping("/accounts/{id}")
    Account account(@PathVariable("id") long id, Principal principal) {
        requireOwner(id, principal);
        long balance = new SplittableRandom(id).nextInt(MAX_BALANCE_CENTS);
        return new Account(id, principal.getName(), balance, "EUR");
    }

    @GetMapping("/accounts/{id}/transactions")
    List<Transaction> transactions(@PathVariable("id") long id, @RequestParam(name = "page", defaultValue = "0") int page,
            Principal principal) {
        requireOwner(id, principal);
        if (page < 0 || page >= DemoData.TRANSACTION_PAGES) {
            return List.of();
        }
        SplittableRandom random = new SplittableRandom(id * CENTS_PER_UNIT + page);
        List<Transaction> transactions = new ArrayList<>(DemoData.TRANSACTIONS_PER_PAGE);
        for (int i = 0; i < DemoData.TRANSACTIONS_PER_PAGE; i++) {
            long transactionId = (id * DemoData.TRANSACTION_PAGES + page) * DemoData.TRANSACTIONS_PER_PAGE + i;
            transactions.add(new Transaction(transactionId, MERCHANTS.get(random.nextInt(MERCHANTS.size())),
                    random.nextInt(MAX_AMOUNT_CENTS)));
        }
        return transactions;
    }

    private static void requireOwner(long accountId, Principal principal) {
        if (!principal.getName().equals(DemoData.ownerOf(accountId))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }
}
