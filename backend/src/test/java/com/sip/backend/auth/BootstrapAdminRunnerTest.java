package com.sip.backend.auth;

import com.sip.backend.entity.User;
import com.sip.backend.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class BootstrapAdminRunnerTest {
    @Mock UserRepository users;
    @Mock PasswordEncoder encoder;

    @Test
    void createsFirstAdministratorFromBackendEnvironmentValues() throws Exception {
        when(users.existsByUsername("ops-admin")).thenReturn(false);
        when(encoder.encode("a-new-long-unique-password")).thenReturn("encoded-password-hash");
        new BootstrapAdminRunner(users, encoder, "ops-admin", "a-new-long-unique-password").run();
        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(users).save(captor.capture());
        assertEquals("ops-admin", captor.getValue().username);
        assertEquals("encoded-password-hash", captor.getValue().passwordHash);
        assertEquals(User.Role.ADMIN, captor.getValue().role);
        assertTrue(captor.getValue().enabled);
    }

    @Test
    void doesNotOverwriteAnExistingAdministrator() throws Exception {
        when(users.existsByUsername("ops-admin")).thenReturn(true);
        new BootstrapAdminRunner(users, encoder, "ops-admin", "a-new-long-unique-password").run();
        verify(users, never()).save(any(User.class));
        verifyNoInteractions(encoder);
    }

    @Test
    void blankOrShortBootstrapValuesDoNotCreateAnAccount() throws Exception {
        new BootstrapAdminRunner(users, encoder, "", "").run();
        new BootstrapAdminRunner(users, encoder, "ops-admin", "short").run();
        verifyNoInteractions(users, encoder);
    }
}
