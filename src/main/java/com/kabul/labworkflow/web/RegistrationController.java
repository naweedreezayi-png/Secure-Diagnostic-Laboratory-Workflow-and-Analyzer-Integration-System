package com.kabul.labworkflow.web;

import com.kabul.labworkflow.domain.Role;
import com.kabul.labworkflow.domain.User;
import com.kabul.labworkflow.repository.UserRepository;
import com.kabul.labworkflow.security.ClientIpResolver;
import com.kabul.labworkflow.security.RegistrationRateLimiter;
import com.kabul.labworkflow.service.AuditService;
import com.kabul.labworkflow.web.dto.RegisterRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Public patient self-registration (the login page's "Register" form).
 * <p>
 * Safe by construction: the account is always created with the PATIENT role
 * (the request has no role field), a patient can only ever read results of
 * orders linked to their own username, and registrations are limited per IP.
 * The path is under /api/v1/auth/**, which SecurityConfig already permits
 * without a token.
 */
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class RegistrationController {

    private static final Logger log = LoggerFactory.getLogger(RegistrationController.class);

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final RegistrationRateLimiter rateLimiter;
    private final ClientIpResolver clientIpResolver;
    private final AuditService auditService;

    @PostMapping("/register")
    public ResponseEntity<?> register(@Valid @RequestBody RegisterRequest request, HttpServletRequest httpRequest) {
        String clientIp = clientIpResolver.resolve(httpRequest);

        if (!rateLimiter.tryAcquire(clientIp)) {
            log.warn("SECURITY registration blocked (too many registrations): ip={}", clientIp);
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .body(Map.of("message", "Too many registrations from this address. Please try again later."));
        }
        if (userRepository.findByUsername(request.username()).isPresent()) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("message", "That username is already taken."));
        }

        userRepository.save(new User(request.username(), passwordEncoder.encode(request.password()), Role.PATIENT));
        try {
            auditService.record(request.username(), "REGISTER_PATIENT", "Auth", clientIp, true, null,
                    "role=PATIENT", "n/a");
        } catch (RuntimeException e) {
            log.error("Could not write audit entry REGISTER_PATIENT", e); // never break registration because of auditing
        }
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(Map.of("message", "Registration successful. You can now log in."));
    }
}
