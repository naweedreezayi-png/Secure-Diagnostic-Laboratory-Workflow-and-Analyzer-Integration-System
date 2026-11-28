package com.kabul.labworkflow.web;

import com.kabul.labworkflow.domain.User;
import com.kabul.labworkflow.repository.UserRepository;
import com.kabul.labworkflow.security.TokenRevocationService;
import com.kabul.labworkflow.service.AuditService;
import com.kabul.labworkflow.web.dto.ChangePasswordRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Lets any logged-in user change their own password. The current password
 * must be supplied again, and all existing tokens of the user are revoked, so
 * the client has to log in again with the new password.
 */
@RestController
@RequestMapping("/api/v1/account")
@RequiredArgsConstructor
public class AccountController {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final TokenRevocationService revocationService;
    private final AuditService auditService;

    @PostMapping("/password")
    @Transactional
    public ResponseEntity<?> changePassword(@Valid @RequestBody ChangePasswordRequest request) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "Authentication required."));
        }
        String username = authentication.getName();
        User user = userRepository.findByUsername(username).orElse(null);

        if (user == null || !passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            auditService.record(username, "CHANGE_PASSWORD", "User", username, false, null,
                    "Wrong current password", "n/a");
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(Map.of("message", "The current password is not correct."));
        }

        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        userRepository.save(user);
        revocationService.revokeAllFor(username);
        auditService.record(username, "CHANGE_PASSWORD", "User", username, true, null, "Password changed", "n/a");
        return ResponseEntity.noContent().build();
    }
}
