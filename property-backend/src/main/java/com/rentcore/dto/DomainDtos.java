package com.rentcore.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

public record DomainDtos() {

        public record PropertyResponse(
                Long id,
                String address,
                BigDecimal areaSqm,
                BigDecimal baseRent,
                String status
        ) {}

        public record MeterReadingRequest(
                @NotNull @DecimalMin("0.0") BigDecimal value,
                @NotNull LocalDate readingDate
        ) {}

        public record MeterReadingResponse(
                Long id,
                Long meterId,
                BigDecimal value,
                LocalDate readingDate
        ) {}

        public record InvoiceResponse(
                Long id,
                String billingPeriod,
                BigDecimal rentAmount,
                BigDecimal utilityAmount,
                BigDecimal totalAmount,
                String status
        ) {}

        public record GenerateInvoicesResponse(
                int createdCount
        ) {}

        public record MaintenanceRequestCreate(
                @NotNull Long propertyId,
                @NotBlank String title,
                @NotBlank @Pattern(regexp = "LOW|MEDIUM|HIGH") String priority
        ) {}

        public record MaintenanceStatusUpdate(
                @NotBlank @Pattern(regexp = "NEW|IN_PROGRESS|RESOLVED|CLOSED") String status
        ) {}

        public record MaintenanceRequestResponse(
                Long id,
                Long propertyId,
                String title,
                String priority,
                String status
        ) {}

        public record AnalyticsSummaryResponse(
                BigDecimal revenue,
                BigDecimal debt,
                long overdueCount
        ) {}

        public record TenantCreateRequest(
                @Email @NotBlank String email,
                @NotBlank @Size(min = 6, max = 100) String password,
                @NotNull Long propertyId
        ) {}

        public record TenantResponse(
                Long id,
                String email,
                String role,
                Long propertyId
        ) {}

        public record PropertyCreateRequest(
                @NotBlank String address,
                @NotNull @DecimalMin("1.0") BigDecimal areaSqm,
                @NotNull @DecimalMin("0.0") BigDecimal baseRent
        ) {}
}