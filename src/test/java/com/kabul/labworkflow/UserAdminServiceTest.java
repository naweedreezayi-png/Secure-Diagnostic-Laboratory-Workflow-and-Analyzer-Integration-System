package com.kabul.labworkflow;

import com.kabul.labworkflow.domain.Role;
import com.kabul.labworkflow.domain.User;
import com.kabul.labworkflow.repository.UserRepository;
import com.kabul.labworkflow.security.TokenRevocationService;
import com.kabul.labworkflow.service.UserAdminService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Plain unit tests (Mockito, no Spring context) of the safety rules of the
 * administrator's user management: nobody can lock the system out by
 * deleting/demoting themselves or the last administrator, and every change
 * revokes the user's tokens.
 */
class UserAdminServiceTest {

    private UserRepository userRepository;
    private TokenRevocationService revocationService;
    private UserAdminService service;

    private User admin1;
    private User admin2;
    private User clinician;

    private static User user(long id, String name, Role role) {
        User u = new User(name, "hash", role);
        u.setId(id);
        return u;
    }

    @BeforeEach
    void setUp() {
        userRepository = Mockito.mock(UserRepository.class);
        revocationService = Mockito.mock(TokenRevocationService.class);
        service = new UserAdminService(userRepository, new BCryptPasswordEncoder(4), revocationService);

        admin1 = user(1, "admin1", Role.ADMINISTRATOR);
        admin2 = user(2, "admin2", Role.ADMINISTRATOR);
        clinician = user(3, "clinician1", Role.CLINICIAN);
        Mockito.when(userRepository.findById(1L)).thenReturn(Optional.of(admin1));
        Mockito.when(userRepository.findById(2L)).thenReturn(Optional.of(admin2));
        Mockito.when(userRepository.findById(3L)).thenReturn(Optional.of(clinician));
        Mockito.when(userRepository.findAll()).thenReturn(List.of(admin1, admin2, clinician));
        Mockito.when(userRepository.save(Mockito.any(User.class))).thenAnswer(i -> i.getArgument(0));

        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "admin1", null, List.of(new SimpleGrantedAuthority("ROLE_ADMINISTRATOR"))));
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void administratorCannotDeleteOwnAccount() {
        assertThrows(IllegalArgumentException.class, () -> service.delete(1L));
        Mockito.verify(userRepository, Mockito.never()).delete(Mockito.any(User.class));
    }

    @Test
    void administratorCannotDisableOrDemoteOwnAccount() {
        assertThrows(IllegalArgumentException.class, () -> service.update(1L, null, Boolean.FALSE, null));
        assertThrows(IllegalArgumentException.class, () -> service.update(1L, Role.CLINICIAN, null, null));
    }

    @Test
    void lastEnabledAdministratorCannotBeDeletedOrDemoted() {
        admin2.setEnabled(false); // admin1 (the caller) is now the only enabled administrator
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "someone-else", null, List.of(new SimpleGrantedAuthority("ROLE_ADMINISTRATOR"))));

        assertThrows(IllegalStateException.class, () -> service.delete(1L));
        assertThrows(IllegalStateException.class, () -> service.update(1L, Role.VERIFIER, null, null));
    }

    @Test
    void anotherAdministratorCanBeDeletedWhenAnEnabledOneRemains() {
        service.delete(2L);
        Mockito.verify(userRepository).delete(admin2);
        Mockito.verify(revocationService).revokeAllFor("admin2");
    }

    @Test
    void changingRoleRevokesTokensImmediately() {
        service.update(3L, Role.VERIFIER, null, null);
        assertEquals(Role.VERIFIER, clinician.getRole());
        Mockito.verify(revocationService).revokeAllFor("clinician1");
    }

    @Test
    void passwordResetStoresAHashNotThePlainText() {
        String before = clinician.getPasswordHash();
        service.update(3L, null, null, "a-new-long-password");
        assertTrue(clinician.getPasswordHash().startsWith("$2"));
        assertTrue(!clinician.getPasswordHash().equals(before));
        assertTrue(!clinician.getPasswordHash().contains("a-new-long-password"));
    }

    @Test
    void duplicateUsernameIsRejected() {
        Mockito.when(userRepository.findByUsername("clinician1")).thenReturn(Optional.of(clinician));
        assertThrows(IllegalArgumentException.class,
                () -> service.create("clinician1", "a-long-enough-password", Role.CLINICIAN));
    }

    @Test
    void unknownUserIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> service.delete(99L));
    }
}
