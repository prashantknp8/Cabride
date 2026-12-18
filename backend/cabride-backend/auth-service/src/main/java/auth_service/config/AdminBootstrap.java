package auth_service.config;

import auth_service.entity.User;
import auth_service.enums.Role;
import auth_service.repository.UserRepository;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration
public class AdminBootstrap {
    @Bean
    ApplicationRunner provisionAdmin(UserRepository users, PasswordEncoder encoder,
        @Value("${CABRIDE_ADMIN_EMAIL:}") String email,
        @Value("${CABRIDE_ADMIN_PASSWORD:}") String password) {
        return args -> {
            if (email.isBlank() && password.isBlank()) return;
            if (email.isBlank() || password.length() < 12 || password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72)
                throw new IllegalStateException("Admin provisioning requires email and password of at least 12 characters and at most 72 UTF-8 bytes");
            var existing = users.findByEmail(email);
            if (existing.isPresent()) {
                if (existing.get().getRole() != Role.ADMIN) throw new IllegalStateException("Admin email already belongs to a non-admin account");
                return;
            }
            User user = new User();
            user.setEmail(email);
            user.setFirstName("Platform"); user.setLastName("Admin");
            user.setRole(Role.ADMIN); user.setPassword(encoder.encode(password));
            user.setAccountNonLocked(true);
            user.setEmailVerified(true);
            user.setFailedAttempts(0);
            user.setCreatedAt(java.time.LocalDateTime.now()); user.setUpdatedAt(user.getCreatedAt());
            users.save(user);
        };
    }
}
