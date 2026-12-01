package com.jangys.payment.gateway;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Component
public class SimulatedPaymentGatewayClient implements PaymentGatewayClient {

	@Override
	public PgApprovalResult approve(
			String idempotencyKey,
			String merchantId,
			String orderId,
			BigDecimal amount,
			String currency
	) {
		return new PgApprovalResult("PG-" + UUID.randomUUID(), Instant.now());
	}

	@Override
	public void cancelByIdempotencyKey(String idempotencyKey, String reason) {
		// No-op in local simulated adapter.
	}
}
