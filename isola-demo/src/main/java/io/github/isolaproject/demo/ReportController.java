// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.demo;

import java.security.Principal;
import java.util.List;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Statement reports: the request body names accounts and filters, so its size varies. */
@RestController
class ReportController {

    record ReportRequest(List<Long> accountIds, String from, String to, List<String> merchants) {
    }

    record Report(String owner, int accounts, int merchants, String from, String to) {
    }

    @PostMapping("/api/reports")
    Report report(@RequestBody ReportRequest request, Principal principal) {
        long owned = request.accountIds() == null ? 0 : request.accountIds().stream()
                .filter(id -> principal.getName().equals(DemoData.ownerOf(id)))
                .count();
        int merchants = request.merchants() == null ? 0 : request.merchants().size();
        return new Report(principal.getName(), (int) owned, merchants, request.from(), request.to());
    }
}
