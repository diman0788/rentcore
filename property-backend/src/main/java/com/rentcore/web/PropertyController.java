package com.rentcore.web;

import com.rentcore.dto.DomainDtos.PropertyCreateRequest;
import com.rentcore.dto.DomainDtos.PropertyResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping("/api/properties")
public class PropertyController {

    private final JdbcTemplate jdbcTemplate;

    public PropertyController(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('LANDLORD', 'ADMIN')")
    public List<PropertyResponse> getProperties(Authentication auth) {
        boolean isAdmin = auth.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));

        String sql = isAdmin
                ? """
                  SELECT id, address, area_sqm, base_rent, status
                  FROM properties
                  ORDER BY id
                  """
                : """
                  SELECT p.id, p.address, p.area_sqm, p.base_rent, p.status
                  FROM properties p
                  JOIN users u ON u.id = p.owner_id
                  WHERE LOWER(u.email) = LOWER(?)
                  ORDER BY p.id
                  """;

        Object[] args = isAdmin ? new Object[]{} : new Object[]{auth.getName()};
        return jdbcTemplate.query(sql, (rs, i) -> new PropertyResponse(
                rs.getLong("id"),
                rs.getString("address"),
                rs.getBigDecimal("area_sqm"),
                rs.getBigDecimal("base_rent"),
                rs.getString("status")
        ), args);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('LANDLORD', 'ADMIN')")
    @Transactional
    public PropertyResponse createProperty(
            @Valid @RequestBody PropertyCreateRequest body,
            Authentication auth
    ) {
        Long ownerId = jdbcTemplate.queryForObject(
                "SELECT id FROM users WHERE LOWER(email) = LOWER(?)",
                Long.class,
                auth.getName()
        );
        if (ownerId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Пользователь не найден");
        }

        String normalizedAddress = body.address().trim();

        Long id = jdbcTemplate.queryForObject(
                """
                INSERT INTO properties (owner_id, address, area_sqm, base_rent, status)
                VALUES (?, ?, ?, ?, 'AVAILABLE')
                RETURNING id
                """,
                Long.class,
                ownerId,
                normalizedAddress,
                body.areaSqm(),
                body.baseRent()
        );

        return new PropertyResponse(
                id,
                normalizedAddress,
                body.areaSqm(),
                body.baseRent(),
                "AVAILABLE"
        );
    }
}