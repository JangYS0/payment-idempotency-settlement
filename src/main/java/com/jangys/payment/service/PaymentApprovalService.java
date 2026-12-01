package com.jangys.payment.service;

import com.jangys.payment.domain.PaymentOrder;
import com.jangys.payment.domain.PaymentStatus;
import com.jangys.payment.exception.IdempotencyConflictException;
import com.jangys.payment.exception.PaymentInProgressException;
import com.jangys.payment.gateway.PaymentGatewayClient;
import com.jangys.payment.gateway.PgApprovalResult;
import com.jangys.payment.gateway.PgDeclinedException;
import com.jangys.payment.gateway.PgTimeoutException;
import com.jangys.payment.web.PaymentApproveRequest;
import com.jangys.payment.web.PaymentResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.util.Optional;

/**
 * Orchestrates payment approval WITHOUT holding an enclosing @Transactional boundary:
 * Phase 1 (short TX): Reserve PENDING record guarded by unique idempotency_key.
 * Phase 2 (no DB TX): Invoke external PG approval API.
 * Phase 3 (short TX): Commit terminal state (APPROVED / FAILED / COMPENSATED / RECONCILIATION_REQUIRED).
 */
@Service
public class PaymentApprovalService {

	private static final int RACE_POLL_ATTEMPTS = 25;
	private static final long RACE_POLL_SLEEP_MS = 25L;

	private final PaymentTransactionHandler txHandler;
	private final PaymentGatewayClient gatewayClient;
	private final int maxCompensationRetries;

	public PaymentApprovalService(
			PaymentTransactionHandler txHandler,
			PaymentGatewayClient gatewayClient,
			@Value("${payment.compensation.max-retries:2}") int maxCompensationRetries
	) {
		this.txHandler = txHandler;
		this.gatewayClient = gatewayClient;
		this.maxCompensationRetries = Math.max(1, maxCompensationRetries);
	}

	public PaymentResponse approve(String idempotencyKey, PaymentApproveRequest request) {
		String requestHash = RequestFingerprint.sha256(
				request.merchantId(),
				request.orderId(),
				request.amount(),
				request.currency()
		);

		Optional<PaymentOrder> existing = txHandler.findByIdempotencyKey(idempotencyKey);
		if (existing.isPresent()) {
			return replayExisting(idempotencyKey, requestHash);
		}

		PaymentOrder reserved;
		try {
			reserved = txHandler.reservePending(
					idempotencyKey,
					requestHash,
					request.merchantId(),
					request.orderId(),
					request.amount(),
					request.currency()
			);
		} catch (DataIntegrityViolationException concurrentWinner) {
			return replayExisting(idempotencyKey, requestHash);
		}

		try {
			PgApprovalResult result = gatewayClient.approve(
					idempotencyKey,
					reserved.getMerchantId(),
					reserved.getOrderId(),
					reserved.getAmount(),
					reserved.getCurrency()
			);
			PaymentOrder approved = txHandler.markApproved(
					reserved.getId(),
					result.pgTransactionId(),
					result.approvedAt()
			);
			return PaymentResponse.from(approved, false);
		} catch (PgDeclinedException declined) {
			PaymentOrder failed = txHandler.markFailed(reserved.getId(), declined.getMessage());
			return PaymentResponse.from(failed, false);
		} catch (PgTimeoutException timeout) {
			PaymentOrder resolved = compensateOnTimeout(reserved.getId(), idempotencyKey, timeout.getMessage());
			return PaymentResponse.from(resolved, false);
		}
	}

	public PaymentResponse getPayment(Long paymentId) {
		return PaymentResponse.from(txHandler.findById(paymentId), false);
	}

	public PaymentResponse cancel(Long paymentId, String reason) {
		PaymentOrder existing = txHandler.findById(paymentId);
		if (existing.getStatus() == PaymentStatus.CANCELED || existing.getStatus() == PaymentStatus.COMPENSATED) {
			return PaymentResponse.from(existing, true);
		}
		if (existing.getStatus() != PaymentStatus.APPROVED) {
			throw new IllegalStateException("Only APPROVED payments can be canceled (current: " + existing.getStatus() + ")");
		}
		if (existing.isSettled()) {
			throw new IllegalStateException("Cannot directly cancel an already settled payment; issue a refund entry instead.");
		}

		gatewayClient.cancelByIdempotencyKey(existing.getIdempotencyKey(), reason);
		PaymentOrder canceled = txHandler.markCanceled(paymentId, reason);
		return PaymentResponse.from(canceled, false);
	}

	private PaymentOrder compensateOnTimeout(Long paymentId, String idempotencyKey, String timeoutMessage) {
		Exception lastError = null;
		for (int attempt = 1; attempt <= maxCompensationRetries; attempt++) {
			try {
				gatewayClient.cancelByIdempotencyKey(idempotencyKey, "Net-cancel after PG timeout: " + timeoutMessage);
				return txHandler.markCompensated(paymentId, "Net-canceled after PG timeout: " + timeoutMessage);
			} catch (RuntimeException ex) {
				lastError = ex;
			}
		}
		String detail = "Net-cancel failed after " + maxCompensationRetries + " attempts: "
				+ (lastError != null ? lastError.getMessage() : timeoutMessage);
		return txHandler.markReconciliationRequired(paymentId, detail);
	}

	private PaymentResponse replayExisting(String idempotencyKey, String requestHash) {
		for (int i = 0; i < RACE_POLL_ATTEMPTS; i++) {
			PaymentOrder current = txHandler.findByIdempotencyKey(idempotencyKey)
					.orElseThrow(() -> new PaymentInProgressException(
							"Concurrent payment state unavailable for key: " + idempotencyKey));
			if (!current.getRequestHash().equals(requestHash)) {
				throw new IdempotencyConflictException(
						"Idempotency-Key '" + idempotencyKey + "' was already used with a different payment payload.");
			}
			if (current.getStatus() != PaymentStatus.PENDING) {
				return PaymentResponse.from(current, true);
			}
			try {
				Thread.sleep(RACE_POLL_SLEEP_MS);
			} catch (InterruptedException ie) {
				Thread.currentThread().interrupt();
				throw new PaymentInProgressException("Interrupted while waiting for in-flight payment: " + idempotencyKey);
			}
		}
		throw new PaymentInProgressException("Payment with Idempotency-Key '" + idempotencyKey + "' is still processing.");
	}
}
