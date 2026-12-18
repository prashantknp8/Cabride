package com.cabride.admin;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.filter.OncePerRequestFilter;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
@Configuration
public class AdminSecurity {
 @Bean SecurityFilterChain chain(HttpSecurity http, @Value("${jwt.secret}") String secret) throws Exception {
  var key=Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
  var parser=Jwts.parser().verifyWith(key).build();
  var filter=new OncePerRequestFilter(){
   @Override protected void doFilterInternal(HttpServletRequest req,HttpServletResponse res,FilterChain chain) throws ServletException,IOException {
    String header=req.getHeader("Authorization");
    if(header!=null && header.startsWith("Bearer ")) {
     try {
      var claims=parser.parseSignedClaims(header.substring(7)).getPayload();
      if(claims.getExpiration()==null || claims.getSubject()==null) throw new IllegalArgumentException();
      String id=UUID.fromString(claims.get("userId",String.class)).toString();
      String role=claims.get("role",String.class);
      if(!List.of("ADMIN","CUSTOMER","DRIVER").contains(role)) throw new IllegalArgumentException();
      SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(id,null,List.of(new SimpleGrantedAuthority("ROLE_"+role))));
     } catch(RuntimeException ex){ SecurityContextHolder.clearContext(); }
    }
    chain.doFilter(req,res);
   }
  };
  return http.csrf(c->c.disable()).sessionManagement(s->s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
   .exceptionHandling(e->e.authenticationEntryPoint((q,r,x)->r.sendError(401)).accessDeniedHandler((q,r,x)->r.sendError(403)))
   .authorizeHttpRequests(a->a.requestMatchers("/api/admin","/api/admin/**").hasRole("ADMIN").anyRequest().denyAll())
   .addFilterBefore(filter,UsernamePasswordAuthenticationFilter.class).build();
 }
}
