// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.demo;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** The public product catalog: what scrapers harvest. Search is authenticated and costly. */
@RestController
@RequestMapping("/api")
class ProductController {

    private static final int MAX_SEARCH_RESULTS = 20;
    private static final int DESCRIPTION_SENTENCES = 8;
    private static final List<String> ADJECTIVES =
            List.of("Compact", "Classic", "Smart", "Rugged", "Silent", "Bright", "Eco", "Pro");
    private static final List<String> NOUNS =
            List.of("Kettle", "Lamp", "Backpack", "Headphones", "Desk", "Bicycle", "Camera", "Blender");
    private static final long PRICE_STEP_CENTS = 37;
    private static final long MIN_PRICE_CENTS = 499;

    record ProductSummary(int id, String name, long priceCents) {
    }

    record Product(int id, String name, long priceCents, String description) {
    }

    @GetMapping("/products")
    List<ProductSummary> products(@RequestParam(name = "page", defaultValue = "0") int page) {
        if (page < 0) {
            return List.of();
        }
        List<ProductSummary> summaries = new ArrayList<>(DemoData.PRODUCTS_PER_PAGE);
        int first = page * DemoData.PRODUCTS_PER_PAGE + 1;
        for (int id = first; id < first + DemoData.PRODUCTS_PER_PAGE && id <= DemoData.PRODUCTS; id++) {
            summaries.add(summary(id));
        }
        return summaries;
    }

    @GetMapping("/products/{id}")
    Product product(@PathVariable("id") int id) {
        if (id < 1 || id > DemoData.PRODUCTS) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        ProductSummary summary = summary(id);
        StringBuilder description = new StringBuilder();
        for (int i = 0; i < DESCRIPTION_SENTENCES; i++) {
            description.append("The ").append(summary.name()).append(" is built to last and easy to use. ");
        }
        return new Product(id, summary.name(), summary.priceCents(), description.toString().strip());
    }

    @GetMapping("/search")
    List<ProductSummary> search(@RequestParam("q") String query) {
        String needle = query.toLowerCase(Locale.ROOT);
        List<ProductSummary> matches = new ArrayList<>();
        // A deliberate full scan: search is the costly endpoint that resource abuse targets.
        for (int id = 1; id <= DemoData.PRODUCTS && matches.size() < MAX_SEARCH_RESULTS; id++) {
            ProductSummary summary = summary(id);
            if (summary.name().toLowerCase(Locale.ROOT).contains(needle)) {
                matches.add(summary);
            }
        }
        return matches;
    }

    private static ProductSummary summary(int id) {
        String name = ADJECTIVES.get(id % ADJECTIVES.size()) + " " + NOUNS.get((id / ADJECTIVES.size()) % NOUNS.size())
                + " " + id;
        return new ProductSummary(id, name, MIN_PRICE_CENTS + id * PRICE_STEP_CENTS);
    }
}
