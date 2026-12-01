package com.jangys.payment.web;

import com.jangys.payment.domain.PaymentOrder;
import com.jangys.payment.domain.PaymentStatus;

import java.math.BigDecimal;
import java.time.Instant;

public record PaymentResponse(
		Long id,
		String idempotencyKey,
		String merchantId,
		String orderId,
		BigDecimal amount,
		String currency,
		PaymentStatus status,
		String pgTransactionId,
		String failureReason,
		boolean settled,
		boolean replayed,
		Instant approvedAt
) {
	public static PaymentResponse from(PaymentOrder order, boolean replayed) {
		return new PaymentResponse(
				order.getId(),
				order.getIdempotencyKey(),
				order.getMerchantId(),
				order.getOrderId(),
				order.getAmount(),
				order.getCurrency(),
				order.getStatus(),
				order.getPgTransactionId(),
				order.getFailureReason(),
				order.isSettled(),
				replayed,
				order.getApprovedAt()
		);
	}
}
