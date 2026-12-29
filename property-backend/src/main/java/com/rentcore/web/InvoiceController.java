package com.rentcore.web;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rentcore.dto.DomainDtos.GenerateInvoicesResponse;
import com.rentcore.dto.DomainDtos.InvoiceResponse;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/invoices")
public class InvoiceController {

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public InvoiceController(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('TENANT', 'LANDLORD', 'ADMIN')")
    public List<?> getInvoices(Authentication auth) {
        boolean isTenant = auth.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_TENANT"));

        String sql = isTenant
                ? """
                  SELECT i.id,
                         TO_CHAR(i.billing_period, 'YYYY-MM') AS billing_period,
                         i.rent_amount, i.utility_amount, i.total_amount, i.status
                  FROM invoices i
                  JOIN leases l ON l.id = i.lease_id
                  JOIN users u ON u.id = l.tenant_id
                  WHERE LOWER(u.email) = LOWER(?)
                  ORDER BY i.billing_period DESC, i.id DESC
                  """
                : """
                  SELECT id,
                         TO_CHAR(billing_period, 'YYYY-MM') AS billing_period,
                         rent_amount, utility_amount, total_amount, status
                  FROM invoices
                  ORDER BY billing_period DESC, id DESC
                  """;

        return isTenant
                ? jdbcTemplate.query(sql, (rs, i) -> new InvoiceResponse(
                rs.getLong("id"),
                rs.getString("billing_period"),
                rs.getBigDecimal("rent_amount"),
                rs.getBigDecimal("utility_amount"),
                rs.getBigDecimal("total_amount"),
                rs.getString("status")
        ), auth.getName())
                : jdbcTemplate.query(sql, (rs, i) -> new InvoiceResponse(
                rs.getLong("id"),
                rs.getString("billing_period"),
                rs.getBigDecimal("rent_amount"),
                rs.getBigDecimal("utility_amount"),
                rs.getBigDecimal("total_amount"),
                rs.getString("status")
        ));
    }

    @PostMapping("/generate")
    @PreAuthorize("hasAnyRole('LANDLORD', 'ADMIN')")
    @Transactional
    public GenerateInvoicesResponse generateInvoices(
            @RequestParam String period,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey
    ) {
        String endpoint = "POST /api/invoices/generate:" + period;
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            GenerateInvoicesResponse cached = findCached(idempotencyKey, endpoint, GenerateInvoicesResponse.class);
            if (cached != null) {
                return cached;
            }
        }

        YearMonth ym = YearMonth.parse(period);
        LocalDate billingPeriod = ym.atDay(1);
        LocalDate dueDate = ym.atDay(20);

        var activeLeases = jdbcTemplate.queryForList(
                "SELECT id, property_id, rent_amount FROM leases WHERE status = 'ACTIVE'"
        );

        int createdCount = 0;
        for (Map<String, Object> lease : activeLeases) {
            Long leaseId = ((Number) lease.get("id")).longValue();
            Long propertyId = ((Number) lease.get("property_id")).longValue();
            BigDecimal rentAmount = (BigDecimal) lease.get("rent_amount");

            Integer existing = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM invoices WHERE lease_id = ? AND billing_period = ?",
                    Integer.class,
                    leaseId,
                    Date.valueOf(billingPeriod)
            );
            if (existing != null && existing > 0) {
                continue;
            }

            BigDecimal utilityAmount = calculateUtilityDelta(propertyId);
            BigDecimal totalAmount = rentAmount.add(utilityAmount);

            jdbcTemplate.update(
                    """
                    INSERT INTO invoices (lease_id, billing_period, rent_amount, utility_amount, total_amount, status, due_date)
                    VALUES (?, ?, ?, ?, ?, 'PENDING', ?)
                    """,
                    leaseId,
                    Date.valueOf(billingPeriod),
                    rentAmount,
                    utilityAmount,
                    totalAmount,
                    Date.valueOf(dueDate)
            );
            createdCount++;
        }

        GenerateInvoicesResponse response = new GenerateInvoicesResponse(createdCount);
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            saveIdempotency(idempotencyKey, endpoint, response);
        }
        return response;
    }

    @PatchMapping("/{id}/pay")
    @PreAuthorize("hasAnyRole('TENANT', 'LANDLORD', 'ADMIN')")
    @Transactional
    public InvoiceResponse payInvoice(
            @PathVariable Long id,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey
    ) {
        String endpoint = "PATCH /api/invoices/" + id + "/pay";
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            InvoiceResponse cached = findCached(idempotencyKey, endpoint, InvoiceResponse.class);
            if (cached != null) {
                return cached;
            }
        }

        int updated = jdbcTemplate.update(
                """
                UPDATE invoices
                SET status = 'PAID', paid_at = NOW()
                WHERE id = ? AND status <> 'PAID'
                """,
                id
        );
        if (updated == 0) {
            var existing = jdbcTemplate.query(
                    """
                    SELECT id, TO_CHAR(billing_period, 'YYYY-MM') AS billing_period,
                           rent_amount, utility_amount, total_amount, status
                    FROM invoices WHERE id = ?
                    """,
                    (rs, i) -> new InvoiceResponse(
                            rs.getLong("id"),
                            rs.getString("billing_period"),
                            rs.getBigDecimal("rent_amount"),
                            rs.getBigDecimal("utility_amount"),
                            rs.getBigDecimal("total_amount"),
                            rs.getString("status")
                    ),
                    id
            );
            if (existing.isEmpty()) {
                throw new IllegalArgumentException("Квитанция id=" + id + " не найдена");
            }
            return existing.get(0);
        }

        InvoiceResponse paid = jdbcTemplate.queryForObject(
                """
                SELECT id, TO_CHAR(billing_period, 'YYYY-MM') AS billing_period,
                       rent_amount, utility_amount, total_amount, status
                FROM invoices WHERE id = ?
                """,
                (rs, i) -> new InvoiceResponse(
                        rs.getLong("id"),
                        rs.getString("billing_period"),
                        rs.getBigDecimal("rent_amount"),
                        rs.getBigDecimal("utility_amount"),
                        rs.getBigDecimal("total_amount"),
                        rs.getString("status")
                ),
                id
        );

        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            saveIdempotency(idempotencyKey, endpoint, paid);
        }
        return paid;
    }

    private BigDecimal calculateUtilityDelta(Long propertyId) {
        var meters = jdbcTemplate.queryForList(
                "SELECT id, tariff_rate FROM meters WHERE property_id = ?",
                propertyId
        );
        BigDecimal total = BigDecimal.ZERO;

        for (Map<String, Object> meter : meters) {
            Long meterId = ((Number) meter.get("id")).longValue();
            BigDecimal tariff = (BigDecimal) meter.get("tariff_rate");

            var lastTwo = jdbcTemplate.query(
                    """
                    SELECT value FROM meter_readings
                    WHERE meter_id = ?
                    ORDER BY reading_date DESC, id DESC
                    LIMIT 2
                    """,
                    (rs, i) -> rs.getBigDecimal("value"),
                    meterId
            );

            if (lastTwo.size() >= 2) {
                BigDecimal delta = lastTwo.get(0).subtract(lastTwo.get(1));
                if (delta.signum() > 0) {
                    total = total.add(delta.multiply(tariff));
                }
            }
        }
        return total;
    }

    private <T> T findCached(String key, String endpoint, Class<T> type) {
        var rows = jdbcTemplate.query(
                "SELECT response_body FROM idempotency_keys WHERE idempotency_key = ? AND endpoint = ?",
                (rs, i) -> rs.getString("response_body"),
                key,
                endpoint
        );
        if (rows.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.readValue(rows.get(0), type);
        } catch (JsonProcessingException e) {
            return null;
        }
    }

    private void saveIdempotency(String key, String endpoint, Object payload) {
        try {
            String json = objectMapper.writeValueAsString(payload);
            jdbcTemplate.update(
                    """
                    INSERT INTO idempotency_keys (idempotency_key, endpoint, response_body)
                    VALUES (?, ?, ?)
                    ON CONFLICT (idempotency_key) DO NOTHING
                    """,
                    key,
                    endpoint,
                    json
            );
        } catch (JsonProcessingException ignored) {
        }
    }
}