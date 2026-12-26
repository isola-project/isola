// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.demo;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;

/**
 * API-style security: form login at {@code POST /login} answers 200 or 401 (no redirects), a
 * session cookie authenticates later requests, the catalog is public. CSRF protection is off
 * because the demo has no browser front end.
 */
@Configuration(proxyBeanMethods = false)
class SecurityConfiguration {

    private static final String ROLE = "CUSTOMER";

    @Bean
    SecurityFilterChain api(HttpSecurity http) throws Exception {
        return http
                .authorizeHttpRequests(requests -> requests
                        .requestMatchers("/api/products", "/api/products/**", "/actuator/**", "/error").permitAll()
                        .anyRequest().authenticated())
                .formLogin(login -> login
                        .successHandler((request, response, authentication) -> response.setStatus(HttpStatus.OK.value()))
                        .failureHandler((request, response, exception) ->
                                response.setStatus(HttpStatus.UNAUTHORIZED.value())))
                .logout(logout -> logout.logoutSuccessHandler(new HttpStatusReturningLogoutSuccessHandler()))
                .exceptionHandling(errors -> errors.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .csrf(csrf -> csrf.disable())
                .build();
    }

    @Bean
    UserDetailsService customers() {
        List<UserDetails> users = DemoData.customers().stream()
                .map(name -> User.withUsername(name).password(DemoData.password(name)).roles(ROLE).build())
                .toList();
        return new InMemoryUserDetailsManager(users);
    }

    /**
     * Plain-text passwords, for the demo only. With the default delegating encoder, Spring
     * Security checks unknown usernames against a dummy BCrypt hash, which would make simulated
     * credential stuffing CPU-bound. Real applications must keep a slow, salted hash.
     */
    @Bean
    PasswordEncoder demoPasswordEncoder() {
        return new PlainTextPasswordEncoder();
    }

    /** Compares passwords in constant time; stores them as given. Demo only. */
    static final class PlainTextPasswordEncoder implements PasswordEncoder {

        @Override
        public String encode(CharSequence rawPassword) {
            return rawPassword.toString();
        }

        @Override
        public boolean matches(CharSequence rawPassword, String encodedPassword) {
            return encodedPassword != null && MessageDigest.isEqual(
                    rawPassword.toString().getBytes(StandardCharsets.UTF_8),
                    encodedPassword.getBytes(StandardCharsets.UTF_8));
        }
    }
}
