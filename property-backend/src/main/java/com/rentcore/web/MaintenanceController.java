package com.rentcore.web;

import com.rentcore.dto.DomainDtos.MaintenanceRequestCreate;
import com.rentcore.dto.DomainDtos.MaintenanceRequestResponse;
import com.rentcore.dto.DomainDtos.MaintenanceStatusUpdate;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.sql.PreparedStatement;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/requests")
public class MaintenanceController {

    private final JdbcTemplate jdbcTemplate;

    public MaintenanceController(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('TENANT', 'LANDLORD', 'ADMIN')")
    public List<MaintenanceRequestResponse> getRequests(Authentication auth) {
        boolean isTenant = auth.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_TENANT"));

        String sql = isTenant
                ? """
                  SELECT mr.id, mr.property_id, mr.title, mr.priority, mr.status
                  FROM maintenance_requests mr
                  JOIN users u ON u.id = mr.author_id
                  WHERE LOWER(u.email) = LOWER(?)
                  ORDER BY mr.created_at DESC, mr.id DESC
                  """
                : """
                  SELECT id, property_id, title, priority, status
                  FROM maintenance_requests
                  ORDER BY created_at DESC, id DESC
                  """;

        Object[] args = isTenant ? new Object[]{auth.getName()} : new Object[]{};
        return jdbcTemplate.query(sql, (rs, i) -> new MaintenanceRequestResponse(
                rs.getLong("id"),
                rs.getLong("property_id"),
                rs.getString("title"),
                rs.getString("priority"),
                rs.getString("status")
        ), args);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('TENANT', 'LANDLORD', 'ADMIN')")
    @Transactional
    public MaintenanceRequestResponse createRequest(
            @Valid @RequestBody MaintenanceRequestCreate body,
            Authentication auth
    ) {
        Long authorId = jdbcTemplate.queryForObject(
                "SELECT id FROM users WHERE LOWER(email) = LOWER(?)",
                Long.class,
                auth.getName()
        );

        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(con -> {
            PreparedStatement ps = con.prepareStatement(
                    """
                    INSERT INTO maintenance_requests (property_id, author_id, title, priority, status)
                    VALUES (?, ?, ?, ?, 'NEW')
                    """,
                    new String[]{"id"}
            );
            ps.setLong(1, body.propertyId());
            ps.setLong(2, authorId);
            ps.setString(3, body.title());
            ps.setString(4, body.priority());
            return ps;
        }, keyHolder);

        Long id = extractId(keyHolder);
        return new MaintenanceRequestResponse(
                id,
                body.propertyId(),
                body.title(),
                body.priority(),
                "NEW"
        );
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAnyRole('LANDLORD', 'ADMIN')")
    @Transactional
    public MaintenanceRequestResponse updateStatus(
            @PathVariable Long id,
            @Valid @RequestBody MaintenanceStatusUpdate body
    ) {
        int updated = jdbcTemplate.update(
                """
                UPDATE maintenance_requests
                SET status = ?, updated_at = NOW()
                WHERE id = ?
                """,
                body.status(),
                id
        );
        if (updated == 0) {
            throw new IllegalArgumentException("Заявка id=" + id + " не найдена");
        }

        return jdbcTemplate.queryForObject(
                "SELECT id, property_id, title, priority, status FROM maintenance_requests WHERE id = ?",
                (rs, i) -> new MaintenanceRequestResponse(
                        rs.getLong("id"),
                        rs.getLong("property_id"),
                        rs.getString("title"),
                        rs.getString("priority"),
                        rs.getString("status")
                ),
                id
        );
    }

    private Long extractId(KeyHolder keyHolder) {
        Map<String, Object> keys = keyHolder.getKeys();
        if (keys != null && keys.get("id") instanceof Number num) {
            return num.longValue();
        }
        Number key = keyHolder.getKey();
        return key != null ? key.longValue() : null;
    }
}