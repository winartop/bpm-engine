package com.bpmengine.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/** TRD §6.4. */
public record CreateApplicationRequest(
        @NotBlank @Size(min = 3, max = 100) String applicantName,
        @NotNull @Pattern(regexp = "^\\d{16}$", message = "must be exactly 16 digits") String nationalId,
        @NotNull @Positive @Digits(integer = 12, fraction = 2) @DecimalMax("999999999999") BigDecimal loanAmount,
        @NotNull @Min(6) @Max(60) Integer tenorMonths) {

    public CreateApplicationRequest {
        // Same amount, same request hash: 100 and 100.00 must not look like different bodies.
        loanAmount = loanAmount == null ? null : loanAmount.stripTrailingZeros();
    }
}
