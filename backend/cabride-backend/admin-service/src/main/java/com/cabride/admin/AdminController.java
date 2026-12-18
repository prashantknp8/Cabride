package com.cabride.admin;
import java.util.Map;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
@RestController
@RequestMapping("/api/admin")
public class AdminController {
 @GetMapping("/me") public Map<String,String> me(Authentication auth){return Map.of("userId",auth.getName(),"role","ADMIN");}
}
