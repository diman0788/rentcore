package com.rentcore.web;

import com.rentcore.dto.DomainDtos.AnalyticsSummaryResponse;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Map;

@RestController
@RequestMapping("/api/analytics")
public class AnalyticsController {

    private final JdbcTemplate jdbcTemplate;

    public AnalyticsController(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @GetMapping("/summary")
    @PreAuthorize("hasAnyRole('LANDLORD', 'ADMIN')")
    public AnalyticsSummaryResponse getSummary(@RequestParam String period) {
        LocalDate billingPeriod = YearMonth.parse(period).atDay(1);

        Map<String, Object> row = jdbcTemplate.queryForMap(
                """
                SELECT
                    COALESCE(SUM(CASE WHEN status = 'PAID' THEN total_amount ELSE 0 END), 0) AS revenue,
                    COALESCE(SUM(CASE WHEN status IN ('PENDING', 'OVERDUE') THEN total_amount ELSE 0 END), 0) AS debt,
                    COALESCE(SUM(CASE WHEN status = 'OVERDUE' THEN 1 ELSE 0 END), 0) AS overdue_count
                FROM invoices
                WHERE billing_period = ?
                """,
                Date.valueOf(billingPeriod)
        );

        BigDecimal revenue = (BigDecimal) row.get("revenue");
        BigDecimal debt = (BigDecimal) row.get("debt");
        long overdueCount = ((Number) row.get("overdue_count")).longValue();

        return new AnalyticsSummaryResponse(revenue, debt, overdueCount);
    }
}