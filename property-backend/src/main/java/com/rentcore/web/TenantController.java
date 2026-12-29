package com.rentcore.web;

import com.rentcore.dto.DomainDtos.TenantCreateRequest;
import com.rentcore.dto.DomainDtos.TenantResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;

@RestController
@RequestMapping("/api/tenants")
public class TenantController {

    private final JdbcTemplate jdbcTemplate;
    private final PasswordEncoder passwordEncoder;

    public TenantController(JdbcTemplate jdbcTemplate, PasswordEncoder passwordEncoder) {
        this.jdbcTemplate = jdbcTemplate;
        this.passwordEncoder = passwordEncoder;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('LANDLORD', 'ADMIN')")
    @Transactional
    public TenantResponse registerTenant(@Valid @RequestBody TenantCreateRequest body) {
        String normalizedEmail = body.email().trim().toLowerCase();

        BigDecimal baseRent = jdbcTemplate.query(
                "SELECT base_rent FROM properties WHERE id = ?",
                rs -> rs.next() ? rs.getBigDecimal("base_rent") : null,
                body.propertyId()
        );
        if (baseRent == null) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Объект недвижимости id=" + body.propertyId() + " не найден"
            );
        }

        Integer existing = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM users WHERE LOWER(email) = LOWER(?)",
                Integer.class,
                normalizedEmail
        );
        if (existing != null && existing > 0) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Пользователь с таким email уже существует"
            );
        }

        String passwordHash = passwordEncoder.encode(body.password());
        int atIndex = normalizedEmail.indexOf('@');
        String fullName = atIndex > 0 ? normalizedEmail.substring(0, atIndex) : normalizedEmail;

        Long tenantId = jdbcTemplate.queryForObject(
                """
                INSERT INTO users (email, password_hash, full_name, role)
                VALUES (?, ?, ?, 'TENANT')
                RETURNING id
                """,
                Long.class,
                normalizedEmail,
                passwordHash,
                fullName
        );

        jdbcTemplate.update(
                """
                INSERT INTO leases (property_id, tenant_id, start_date, rent_amount, status)
                VALUES (?, ?, ?, ?, 'ACTIVE')
                """,
                body.propertyId(),
                tenantId,
                LocalDate.now(),
                baseRent
        );

        jdbcTemplate.update(
                """
                UPDATE properties
                SET status = 'OCCUPIED'
                WHERE id = ?
                """,
                body.propertyId()
        );

        return new TenantResponse(tenantId, normalizedEmail, "TENANT", body.propertyId());
    }
}