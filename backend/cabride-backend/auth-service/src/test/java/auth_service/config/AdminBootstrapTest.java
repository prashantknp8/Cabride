package auth_service.config;

import auth_service.entity.User;
import auth_service.enums.Role;
import auth_service.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AdminBootstrapTest {
    private final UserRepository users = mock(UserRepository.class);
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
    private final AdminBootstrap bootstrap = new AdminBootstrap();
    @Test void createsVerifiedAdmin() throws Exception {
        when(users.findByEmail("admin@example.com")).thenReturn(Optional.empty());
        bootstrap.provisionAdmin(users, encoder, "admin@example.com", "test-password-123").run(null);
        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(users).save(captor.capture());
        User user = captor.getValue();
        assertEquals(Role.ADMIN, user.getRole());
        assertTrue(user.isEmailVerified());
        assertTrue(user.isAccountNonLocked());
        assertTrue(encoder.matches("test-password-123", user.getPassword()));
    }
    @Test void skipsWhenUnconfigured() throws Exception {
        bootstrap.provisionAdmin(users, encoder, "", "").run(null);
        verifyNoInteractions(users);
    }
    @Test void refusesToPromoteExistingCustomer() {
        User user = new User(); user.setRole(Role.CUSTOMER);
        when(users.findByEmail("admin@example.com")).thenReturn(Optional.of(user));
        assertThrows(IllegalStateException.class, () -> bootstrap.provisionAdmin(users, encoder, "admin@example.com", "test-password-123").run(null));
        verify(users, never()).save(any());
    }
    @Test void preservesExistingAdmin() throws Exception {
        User user = new User(); user.setRole(Role.ADMIN);
        when(users.findByEmail("admin@example.com")).thenReturn(Optional.of(user));
        bootstrap.provisionAdmin(users, encoder, "admin@example.com", "test-password-123").run(null);
        verify(users, never()).save(any());
    }
}
