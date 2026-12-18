package com.cabride.admin;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.util.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
@WebMvcTest(AdminController.class)
@Import(AdminSecurity.class)
@TestPropertySource(properties="jwt.secret=unit-test-secret-at-least-thirty-two-bytes")
class AdminSecurityTest {
 @Autowired MockMvc mvc;
 String token(String role, long offset){return Jwts.builder().subject("test@example.test").claim("userId",UUID.randomUUID().toString()).claim("role",role).expiration(new Date(System.currentTimeMillis()+offset)).signWith(Keys.hmacShaKeyFor("unit-test-secret-at-least-thirty-two-bytes".getBytes(java.nio.charset.StandardCharsets.UTF_8))).compact();}
 @Test void anonymous() throws Exception {mvc.perform(get("/api/admin/me")).andExpect(status().isUnauthorized());}
 @Test void customer() throws Exception {mvc.perform(get("/api/admin/me").header("Authorization","Bearer "+token("CUSTOMER",60000))).andExpect(status().isForbidden());}
 @Test void driver() throws Exception {mvc.perform(get("/api/admin/me").header("Authorization","Bearer "+token("DRIVER",60000))).andExpect(status().isForbidden());}
 @Test void admin() throws Exception {mvc.perform(get("/api/admin/me").header("Authorization","Bearer "+token("ADMIN",60000))).andExpect(status().isOk());}
 @Test void expired() throws Exception {mvc.perform(get("/api/admin/me").header("Authorization","Bearer "+token("ADMIN",-60000))).andExpect(status().isUnauthorized());}
}
