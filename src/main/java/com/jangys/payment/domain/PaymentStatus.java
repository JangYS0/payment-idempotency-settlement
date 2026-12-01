package com.jangys.payment.domain;

public enum PaymentStatus {
	PENDING,
	APPROVED,
	FAILED,
	COMPENSATED,
	RECONCILIATION_REQUIRED,
	CANCELED
}
