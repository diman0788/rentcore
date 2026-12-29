package com.rentcore.web;

import com.rentcore.dto.DomainDtos.MeterReadingRequest;
import com.rentcore.dto.DomainDtos.MeterReadingResponse;
import jakarta.validation.Valid;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.sql.Date;
import java.util.List;

@RestController
@RequestMapping("/api/meters")
public class MeterReadingController {

    private final JdbcTemplate jdbcTemplate;

    public MeterReadingController(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @PostMapping("/{meterId}/readings")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('TENANT', 'LANDLORD', 'ADMIN')")
    @Transactional
    public MeterReadingResponse submitReading(
            @PathVariable Long meterId,
            @Valid @RequestBody MeterReadingRequest request
    ) {
        List<Long> exists = jdbcTemplate.query(
                "SELECT id FROM meters WHERE id = ?",
                (rs, i) -> rs.getLong("id"),
                meterId
        );
        if (exists.isEmpty()) {
            throw new IllegalArgumentException("Счётчик с id=" + meterId + " не найден");
        }

        Long id;
        try {
            id = jdbcTemplate.queryForObject(
                    """
                    INSERT INTO meter_readings (meter_id, value, reading_date)
                    VALUES (?, ?, ?)
                    RETURNING id
                    """,
                    Long.class,
                    meterId,
                    request.value(),
                    Date.valueOf(request.readingDate())
            );
        } catch (DataAccessException ex) {
            String rootMsg = ex.getMostSpecificCause() != null
                    ? ex.getMostSpecificCause().getMessage()
                    : ex.getMessage();
            throw new IllegalStateException(
                    rootMsg != null && rootMsg.contains("меньше предыдущего")
                            ? "Новое показание не может быть меньше предыдущего"
                            : "Не удалось сохранить показания счётчика"
            );
        }

        return new MeterReadingResponse(
                id,
                meterId,
                request.value(),
                request.readingDate()
        );
    }
}