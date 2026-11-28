package com.kabul.labworkflow.service;

import com.kabul.labworkflow.domain.Role;
import com.kabul.labworkflow.domain.User;
import com.kabul.labworkflow.repository.UserRepository;
import com.kabul.labworkflow.security.Auditable;
import com.kabul.labworkflow.security.TokenRevocationService;
import com.kabul.labworkflow.web.dto.UserResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;

/**
 * User management for administrators: list, create, update (role, enabled,
 * password) and delete.
 * <p>
 * Safety rules, so an administrator cannot lock everybody out by accident:
 * <ul>
 *   <li>you cannot delete, disable or change the role of your own account;</li>
 *   <li>the last enabled administrator can never be deleted, disabled or demoted;</li>
 *   <li>whenever an account is changed or deleted, all of its tokens are revoked
 *       at once, so a changed role or a deleted user takes effect immediately
 *       instead of after the 30-minute access token expires.</li>
 * </ul>
 * Responses never contain the password hash.
 */
@Service
@RequiredArgsConstructor
public class UserAdminService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final TokenRevocationService revocationService;

    @PreAuthorize("hasRole('ADMINISTRATOR')")
    @Transactional(readOnly = true)
    public List<UserResponse> list() {
        return userRepository.findAll().stream()
                .sorted(Comparator.comparing(User::getUsername, String.CASE_INSENSITIVE_ORDER))
                .map(UserResponse::of)
                .toList();
    }

    @PreAuthorize("hasRole('ADMINISTRATOR')")
    @Auditable(action = "CREATE_USER", targetType = "User")
    @Transactional
    public UserResponse create(String username, String password, Role role) {
        if (userRepository.findByUsername(username).isPresent()) {
            throw new IllegalArgumentException("That username is already taken.");
        }
        User saved = userRepository.save(new User(username, passwordEncoder.encode(password), role));
        return UserResponse.of(saved);
    }

    @PreAuthorize("hasRole('ADMINISTRATOR')")
    @Auditable(action = "UPDATE_USER", targetType = "User")
    @Transactional
    public UserResponse update(Long id, Role newRole, Boolean newEnabled, String newPassword) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("User not found."));
        boolean self = isCurrentUser(user);

        boolean roleChanges = newRole != null && newRole != user.getRole();
        boolean disables = Boolean.FALSE.equals(newEnabled) && user.isEnabled();

        if (self && (roleChanges || disables)) {
            throw new IllegalArgumentException("You cannot change the role of, or disable, your own account.");
        }
        if ((roleChanges || disables) && user.getRole() == Role.ADMINISTRATOR && user.isEnabled()
                && countOtherEnabledAdministrators(user) == 0) {
            throw new IllegalStateException("At least one enabled administrator must remain.");
        }

        boolean changed = false;
        if (roleChanges) {
            user.setRole(newRole);
            changed = true;
        }
        if (newEnabled != null && newEnabled != user.isEnabled()) {
            user.setEnabled(newEnabled);
            changed = true;
        }
        if (newPassword != null && !newPassword.isBlank()) {
            user.setPasswordHash(passwordEncoder.encode(newPassword));
            changed = true;
        }
        if (changed) {
            userRepository.save(user);
            revocationService.revokeAllFor(user.getUsername());
        }
        return UserResponse.of(user);
    }

    @PreAuthorize("hasRole('ADMINISTRATOR')")
    @Auditable(action = "DELETE_USER", targetType = "User")
    @Transactional
    public void delete(Long id) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("User not found."));
        if (isCurrentUser(user)) {
            throw new IllegalArgumentException("You cannot delete your own account.");
        }
        if (user.getRole() == Role.ADMINISTRATOR && user.isEnabled()
                && countOtherEnabledAdministrators(user) == 0) {
            throw new IllegalStateException("At least one enabled administrator must remain.");
        }
        userRepository.delete(user);
        revocationService.revokeAllFor(user.getUsername());
    }

    private long countOtherEnabledAdministrators(User except) {
        return userRepository.findAll().stream()
                .filter(u -> u.getRole() == Role.ADMINISTRATOR && u.isEnabled())
                .filter(u -> !u.getId().equals(except.getId()))
                .count();
    }

    private static boolean isCurrentUser(User user) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && user.getUsername().equals(authentication.getName());
    }
}
