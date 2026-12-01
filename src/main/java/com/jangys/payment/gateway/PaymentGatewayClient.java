package com.jangys.payment.gateway;

import java.math.BigDecimal;

public interface PaymentGatewayClient {

	PgApprovalResult approve(
			String idempotencyKey,
			String merchantId,
			String orderId,
			BigDecimal amount,
			String currency
	);

	void cancelByIdempotencyKey(String idempotencyKey, String reason);
}
