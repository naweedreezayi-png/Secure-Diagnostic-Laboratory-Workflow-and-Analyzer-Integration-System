package com.kabul.labworkflow.security;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.security.web.header.writers.StaticHeadersWriter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

/**
 * All sensitive REST resources require authentication (REQ-4.8.1) and
 * role-based authorization is enforced server-side (REQ-4.7.1) via
 * {@code @PreAuthorize} annotations on service methods - never only on
 * the client. Passwords are stored as salted BCrypt hashes (SRS 5.3),
 * never in plaintext.
 * <p>
 * Authentication is stateless JWT (see {@link JwtService},
 * {@link JwtAuthenticationFilter}, {@link com.kabul.labworkflow.web.AuthController}),
 * replacing the HTTP Basic auth used in the previous version of this
 * project. Security headers (CSP/HSTS/etc.) are added via
 * {@code headers(...)} below to reduce the REST surface's exposure ahead
 * of the course's OWASP Top 10 attack/rework phase.
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity(prePostEnabled = true)
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final ApiRateLimitFilter apiRateLimitFilter;

    @Value("${app.cors.allowed-origins:http://localhost:8082}")
    private String allowedOrigins;

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(List.of(allowedOrigins.split(",")));
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("Authorization", "Content-Type"));
        configuration.setAllowCredentials(true);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
            // Stateless JWT API: no server-side session, and therefore no
            // session-riding CSRF vector on state-changing endpoints - see
            // https://docs.spring.io/spring-security/reference/servlet/exploits/csrf.html#csrf-when
            // ("when to use CSRF protection") for why token-auth APIs
            // conventionally disable it.
            .csrf(csrf -> csrf.disable())
            .cors(cors -> cors.configurationSource(corsConfigurationSource()))
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            // Missing/expired/invalid token => 401 (not Spring's default 403), so
            // clients can tell "log in / refresh your token" apart from "you are
            // logged in but not allowed to do this".
            .exceptionHandling(ex -> ex.authenticationEntryPoint((request, response, authException) -> {
                response.setStatus(401);
                response.setContentType("application/json");
                response.setCharacterEncoding("UTF-8");
                response.getWriter().write("{\"message\":\"Authentication required.\"}");
            }))
            .authorizeHttpRequests(auth -> auth
                // Logout needs a valid access token (to know whose tokens to revoke);
                // this rule must come BEFORE the broader /auth/** permit rule.
                .requestMatchers("/api/v1/auth/logout").authenticated()
                .requestMatchers("/api/v1/auth/**").permitAll()
                // H2 web console: a well-known, serious attack surface. By default it
                // is switched off entirely (spring.h2.console.enabled=false). If you
                // enable it for a local session, H2ConsoleSecurityConfig serves it
                // through its own dedicated filter chain that only accepts requests
                // from this machine. Anything that still reaches THIS chain for that
                // path (i.e. when it is disabled) is denied outright.
                .requestMatchers("/h2-console/**").denyAll()
                .requestMatchers("/actuator/health").permitAll()
                // Every other actuator endpoint (metrics, info, ...) can leak
                // internal operational detail - restrict to administrators.
                .requestMatchers("/actuator/**").hasRole("ADMINISTRATOR")
                .requestMatchers("/ws", "/ws/**").permitAll() // STOMP handshake; message-level auth in StompAuthChannelInterceptor
                .requestMatchers("/", "/index.html", "/static/**", "/css/**", "/js/**", "/assets/**", "/favicon.ico").permitAll()
                .requestMatchers("/graphql", "/graphiql/**").authenticated()
                .anyRequest().authenticated()
            )
            .headers(headers -> headers
                .frameOptions(frame -> frame.sameOrigin()) // required for h2-console
                .contentSecurityPolicy(csp -> csp.policyDirectives(
                        // No 'unsafe-inline' anywhere: the frontend (app.js/i18n.js)
                        // uses addEventListener exclusively (no inline onclick=
                        // handlers or inline <script> blocks) and every dynamic
                        // style is applied via CSS classes/custom properties
                        // (no inline style="" attributes) - see app.css /
                        // data-theme light-dark switching. A strict CSP with no
                        // 'unsafe-inline' means that even if an XSS bug were ever
                        // introduced, an injected <script> or onerror= handler
                        // simply would not execute.
                        "default-src 'self'; script-src 'self' https://cdn.jsdelivr.net; "
                        + "style-src 'self'; connect-src 'self' ws: wss:; img-src 'self' data:; "
                        + "object-src 'none'; base-uri 'self'; frame-ancestors 'self'; form-action 'self';"))
                .httpStrictTransportSecurity(hsts -> hsts.includeSubDomains(true).maxAgeInSeconds(31536000))
                .referrerPolicy(referrer -> referrer.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN))
                .addHeaderWriter(new StaticHeadersWriter("Permissions-Policy",
                        "geolocation=(), camera=(), microphone=(), payment=(), usb=()"))
                // Site isolation: no other site may open this app in a window it can
                // script, or load its responses as embedded resources (Spectre-class
                // cross-origin leaks; scanners such as OWASP ZAP flag their absence).
                .addHeaderWriter(new StaticHeadersWriter("Cross-Origin-Opener-Policy", "same-origin"))
                .addHeaderWriter(new StaticHeadersWriter("Cross-Origin-Resource-Policy", "same-origin"))
                .addHeaderWriter(new StaticHeadersWriter("X-Permitted-Cross-Domain-Policies", "none"))
            )
            // Filter order. Spring Security only lets you place a custom filter
            // "before X" if X already has a registered position, so the JWT filter
            // MUST be registered first (anchored on a built-in filter), and only
            // then can the rate limiter be placed in front of it. Doing it in the
            // opposite order fails at startup with "The Filter class
            // JwtAuthenticationFilter does not have a registered order".
            // Resulting chain: ApiRateLimitFilter -> JwtAuthenticationFilter ->
            // UsernamePasswordAuthenticationFilter, so a flood of requests is
            // rejected cheaply before any JWT parsing or database work.
            .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
            .addFilterBefore(apiRateLimitFilter, JwtAuthenticationFilter.class);
        return http.build();
    }
}
