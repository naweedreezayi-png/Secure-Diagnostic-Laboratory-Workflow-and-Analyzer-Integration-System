package com.kabul.labworkflow.security;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.web.SecurityFilterChain;

import java.util.Set;

/**
 * Optional, local-only access to the H2 web console.
 * <p>
 * This configuration exists ONLY when the console is explicitly switched on
 * ({@code H2_CONSOLE_ENABLED=true}, i.e. {@code spring.h2.console.enabled=true}).
 * In the normal, secure default it is not even created.
 * <p>
 * Why a separate filter chain instead of a role check on the main chain: the
 * API authenticates with a JWT sent in the {@code Authorization} header, and a
 * browser cannot add a custom header when you simply open a page, so a
 * "must be ADMINISTRATOR" rule would make the console unreachable. The right
 * protection for a developer database console is network-level: only requests
 * coming from this very machine (loopback) are accepted, so nobody else on the
 * network can use it. The console additionally asks for the database's own
 * login ({@code sa}, empty password). The console's pages use inline scripts,
 * so this chain deliberately does not apply the application's strict CSP.
 * <p>
 * Never enable this on a server reachable by others.
 */
@Configuration
@ConditionalOnProperty(name = "spring.h2.console.enabled", havingValue = "true")
public class H2ConsoleSecurityConfig {

    private static final Set<String> LOOPBACK = Set.of("127.0.0.1", "0:0:0:0:0:0:0:1", "::1");

    @Bean
    @Order(1)
    public SecurityFilterChain h2ConsoleFilterChain(HttpSecurity http) throws Exception {
        http
            .securityMatcher("/h2-console/**")
            .authorizeHttpRequests(auth -> auth.anyRequest().access(
                    (authentication, context) ->
                            new AuthorizationDecision(LOOPBACK.contains(context.getRequest().getRemoteAddr()))))
            .csrf(csrf -> csrf.disable())
            .headers(headers -> headers.frameOptions(frame -> frame.sameOrigin()));
        return http.build();
    }
}
