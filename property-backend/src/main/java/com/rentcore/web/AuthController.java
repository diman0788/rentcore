package com.rentcore.web;

import com.rentcore.dto.AuthDtos.LoginRequest;
import com.rentcore.dto.AuthDtos.LoginResponse;
import com.rentcore.security.JwtService;
import jakarta.validation.Valid;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final JdbcTemplate jdbcTemplate;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthController(JdbcTemplate jdbcTemplate, PasswordEncoder passwordEncoder, JwtService jwtService) {
        this.jdbcTemplate = jdbcTemplate;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    @PostMapping("/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest request) {
        Map<String, Object> user = jdbcTemplate.queryForList(
                        "SELECT email, password_hash, role FROM users WHERE LOWER(email) = LOWER(?)",
                        request.email()
                )
                .stream()
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Неверный email или пароль"));

        String hash = (String) user.get("password_hash");
        if (!passwordEncoder.matches(request.password(), hash)) {
            throw new IllegalArgumentException("Неверный email или пароль");
        }

        String email = (String) user.get("email");
        String role = (String) user.get("role");
        String token = jwtService.generateToken(email, role);
        return new LoginResponse(token, role);
    }
}