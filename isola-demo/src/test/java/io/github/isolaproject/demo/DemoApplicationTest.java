// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.demo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.isolaproject.core.engine.DefaultIsolaEngine;
import io.github.isolaproject.core.engine.GroupStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class DemoApplicationTest {

    private static final String ALICE = "user001";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private DefaultIsolaEngine engine;

    private MockHttpSession login(String username, String password) throws Exception {
        return (MockHttpSession) mvc.perform(post("/login").param("username", username).param("password", password))
                .andExpect(status().isOk())
                .andReturn().getRequest().getSession(false);
    }

    @Test
    void customersSeeTheirOwnAccountsOnly() throws Exception {
        MockHttpSession session = login(ALICE, DemoData.password(ALICE));
        long own = DemoData.accountsOf(ALICE).getFirst();
        long other = DemoData.accountsOf("user002").getFirst();

        mvc.perform(get("/api/me").session(session)).andExpect(status().isOk()).andExpect(jsonPath("$.username").value(ALICE));
        mvc.perform(get("/api/accounts/" + own).session(session)).andExpect(status().isOk());
        mvc.perform(get("/api/accounts/" + own + "/transactions?page=1").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(DemoData.TRANSACTIONS_PER_PAGE));
        mvc.perform(get("/api/accounts/" + other).session(session)).andExpect(status().isNotFound());
    }

    @Test
    void wrongPasswordsAndAnonymousCallsAreRejected() throws Exception {
        mvc.perform(post("/login").param("username", ALICE).param("password", "nope")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void theCatalogIsPublicAndSearchAndReportsNeedALogin() throws Exception {
        mvc.perform(get("/api/products?page=2")).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(DemoData.PRODUCTS_PER_PAGE));
        mvc.perform(get("/api/products/42")).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(42));
        mvc.perform(get("/api/products/0")).andExpect(status().isNotFound());

        MockHttpSession session = login(ALICE, DemoData.password(ALICE));
        mvc.perform(get("/api/search?q=lamp").session(session)).andExpect(status().isOk());
        mvc.perform(post("/api/reports").session(session).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accountIds\":[" + DemoData.accountsOf(ALICE).getFirst() + "],\"from\":\"2026-01\",\"to\":\"2026-02\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accounts").value(1));
    }

    @Test
    void isolaLearnsEveryRouteAndLogin() throws Exception {
        MockHttpSession session = login(ALICE, DemoData.password(ALICE));
        mvc.perform(get("/api/accounts/" + DemoData.accountsOf(ALICE).getFirst()).session(session));

        assertThat(engine.status()).extracting(GroupStatus::endpointGroup)
                .contains("(login)", "GET /api/accounts/{id}");
        mvc.perform(get("/actuator/isola")).andExpect(status().isOk()).andExpect(jsonPath("$.endpointGroups").isArray());
    }

    @Test
    void demoDataIsConsistent() {
        assertThat(DemoData.customers()).hasSize(DemoData.CUSTOMERS);
        for (String customer : DemoData.customers()) {
            assertThat(DemoData.accountsOf(customer)).isNotEmpty()
                    .allSatisfy(id -> assertThat(DemoData.ownerOf(id)).isEqualTo(customer));
        }
        assertThat(DemoData.ownerOf(DemoData.lastAccountId())).isNotNull();
        assertThat(DemoData.ownerOf(DemoData.lastAccountId() + 1)).isNull();
    }
}
