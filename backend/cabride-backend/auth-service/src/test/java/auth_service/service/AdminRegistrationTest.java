package auth_service.service;
import auth_service.dto.RegisterRequest;
import auth_service.enums.Role;
import auth_service.repository.UserRepository;
import auth_service.event.UserEventPublisher;
import auth_service.security.JwtService;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class AdminRegistrationTest {
    @Test void rejectsPublicAdminRegistrationBeforePersistence() {
        UserRepository users = mock(UserRepository.class);
        UserEventPublisher events = mock(UserEventPublisher.class);
        AuthServiceImpl service = new AuthServiceImpl(users, mock(PasswordEncoder.class), mock(JwtService.class), events);
        RegisterRequest request = new RegisterRequest(); request.setRole(Role.ADMIN);
        assertEquals(403, assertThrows(ResponseStatusException.class, () -> service.register(request)).getStatusCode().value());
        verifyNoInteractions(users, events);
    }
}
