package com.jangys.payment.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

@Entity
@Table(
		name = "payment_orders",
		uniqueConstraints = {
				@UniqueConstraint(name = "uk_payment_idempotency_key", columnNames = "idempotency_key")
		},
		indexes = {
				@Index(name = "idx_payment_status_settled_approved_at", columnList = "status, settled, approved_at"),
				@Index(name = "idx_payment_merchant_created_at", columnList = "merchant_id, created_at")
		}
)
public class PaymentOrder {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "idempotency_key", nullable = false, length = 100, updatable = false)
	private String idempotencyKey;

	@Column(name = "request_hash", nullable = false, length = 64, updatable = false)
	private String requestHash;

	@Column(name = "merchant_id", nullable = false, length = 64, updatable = false)
	private String merchantId;

	@Column(name = "order_id", nullable = false, length = 64, updatable = false)
	private String orderId;

	@Column(name = "amount", nullable = false, precision = 19, scale = 2, updatable = false)
	private BigDecimal amount;

	@Column(name = "currency", nullable = false, length = 3, updatable = false)
	private String currency;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false, length = 32)
	private PaymentStatus status;

	@Column(name = "pg_transaction_id", length = 100)
	private String pgTransactionId;

	@Column(name = "failure_reason", length = 255)
	private String failureReason;

	@Column(name = "settled", nullable = false)
	private boolean settled;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "approved_at")
	private Instant approvedAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	@Version
	private Long version;

	protected PaymentOrder() {
	}

	private PaymentOrder(
			String idempotencyKey,
			String requestHash,
			String merchantId,
			String orderId,
			BigDecimal amount,
			String currency,
			Instant now
	) {
		this.idempotencyKey = Objects.requireNonNull(idempotencyKey, "idempotencyKey");
		this.requestHash = Objects.requireNonNull(requestHash, "requestHash");
		this.merchantId = Objects.requireNonNull(merchantId, "merchantId");
		this.orderId = Objects.requireNonNull(orderId, "orderId");
		this.amount = Objects.requireNonNull(amount, "amount");
		this.currency = Objects.requireNonNull(currency, "currency");
		this.status = PaymentStatus.PENDING;
		this.settled = false;
		this.createdAt = now;
		this.updatedAt = now;
	}

	public static PaymentOrder reserve(
			String idempotencyKey,
			String requestHash,
			String merchantId,
			String orderId,
			BigDecimal amount,
			String currency,
			Instant now
	) {
		return new PaymentOrder(idempotencyKey, requestHash, merchantId, orderId, amount, currency, now);
	}

	public void markApproved(String pgTransactionId, Instant approvedAt) {
		requireStatus(PaymentStatus.PENDING, "approve");
		this.status = PaymentStatus.APPROVED;
		this.pgTransactionId = Objects.requireNonNull(pgTransactionId, "pgTransactionId");
		this.approvedAt = Objects.requireNonNull(approvedAt, "approvedAt");
		this.updatedAt = approvedAt;
	}

	public void markFailed(String reason, Instant now) {
		requireStatus(PaymentStatus.PENDING, "fail");
		this.status = PaymentStatus.FAILED;
		this.failureReason = truncate(reason, 255);
		this.updatedAt = now;
	}

	public void markCompensated(String reason, Instant now) {
		requireStatus(PaymentStatus.PENDING, "compensate");
		this.status = PaymentStatus.COMPENSATED;
		this.failureReason = truncate(reason, 255);
		this.updatedAt = now;
	}

	public void markReconciliationRequired(String reason, Instant now) {
		requireStatus(PaymentStatus.PENDING, "flag reconciliation");
		this.status = PaymentStatus.RECONCILIATION_REQUIRED;
		this.failureReason = truncate(reason, 255);
		this.updatedAt = now;
	}

	public void markCanceled(String reason, Instant now) {
		requireStatus(PaymentStatus.APPROVED, "cancel");
		if (this.settled) {
			throw new IllegalStateException("Cannot directly cancel an already settled payment; issue a refund entry instead.");
		}
		this.status = PaymentStatus.CANCELED;
		this.failureReason = truncate(reason, 255);
		this.updatedAt = now;
	}

	public void markSettled(Instant now) {
		requireStatus(PaymentStatus.APPROVED, "settle");
		this.settled = true;
		this.updatedAt = now;
	}

	private void requireStatus(PaymentStatus expected, String action) {
		if (this.status != expected) {
			throw new IllegalStateException(
					"Cannot " + action + " payment in status " + this.status + " (expected " + expected + ")"
			);
		}
	}

	private static String truncate(String s, int maxLen) {
		if (s == null) {
			return null;
		}
		return s.length() <= maxLen ? s : s.substring(0, maxLen);
	}

	public Long getId() { return id; }
	public String getIdempotencyKey() { return idempotencyKey; }
	public String getRequestHash() { return requestHash; }
	public String getMerchantId() { return merchantId; }
	public String getOrderId() { return orderId; }
	public BigDecimal getAmount() { return amount; }
	public String getCurrency() { return currency; }
	public PaymentStatus getStatus() { return status; }
	public String getPgTransactionId() { return pgTransactionId; }
	public String getFailureReason() { return failureReason; }
	public boolean isSettled() { return settled; }
	public Instant getCreatedAt() { return createdAt; }
	public Instant getApprovedAt() { return approvedAt; }
	public Instant getUpdatedAt() { return updatedAt; }
	public Long getVersion() { return version; }
}
