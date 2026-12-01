package com.jangys.payment.web;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record PaymentApproveRequest(
		@NotBlank(message = "merchantId must not be blank")
		String merchantId,

		@NotBlank(message = "orderId must not be blank")
		String orderId,

		@NotNull(message = "amount is required")
		@DecimalMin(value = "1.00", message = "amount must be >= 1.00")
		BigDecimal amount,

		@NotBlank(message = "currency must not be blank")
		@Size(min = 3, max = 3, message = "currency must be a 3-letter ISO code")
		String currency
) {
}
