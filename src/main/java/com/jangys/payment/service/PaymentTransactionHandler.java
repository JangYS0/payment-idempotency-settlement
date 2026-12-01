package com.jangys.payment.service;

import com.jangys.payment.domain.PaymentOrder;
import com.jangys.payment.exception.PaymentNotFoundException;
import com.jangys.payment.repository.PaymentOrderRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;

/**
 * Isolates short database commits from external PG network I/O so HikariCP connections
 * are never held across slow HTTP calls or retry backoffs.
 */
@Service
public class PaymentTransactionHandler {

	private final PaymentOrderRepository paymentOrderRepository;

	public PaymentTransactionHandler(PaymentOrderRepository paymentOrderRepository) {
		this.paymentOrderRepository = paymentOrderRepository;
	}

	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public PaymentOrder reservePending(
			String idempotencyKey,
			String requestHash,
			String merchantId,
			String orderId,
			BigDecimal amount,
			String currency
	) {
		PaymentOrder order = PaymentOrder.reserve(
				idempotencyKey,
				requestHash,
				merchantId,
				orderId,
				amount,
				currency,
				Instant.now()
		);
		return paymentOrderRepository.saveAndFlush(order);
	}

	@Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
	public Optional<PaymentOrder> findByIdempotencyKey(String idempotencyKey) {
		return paymentOrderRepository.findByIdempotencyKey(idempotencyKey);
	}

	@Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
	public PaymentOrder findById(Long paymentId) {
		return paymentOrderRepository.findById(paymentId)
				.orElseThrow(() -> new PaymentNotFoundException("Payment not found: " + paymentId));
	}

	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public PaymentOrder markApproved(Long paymentId, String pgTransactionId, Instant approvedAt) {
		PaymentOrder order = loadRequired(paymentId);
		order.markApproved(pgTransactionId, approvedAt);
		return paymentOrderRepository.saveAndFlush(order);
	}

	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public PaymentOrder markFailed(Long paymentId, String reason) {
		PaymentOrder order = loadRequired(paymentId);
		order.markFailed(reason, Instant.now());
		return paymentOrderRepository.saveAndFlush(order);
	}

	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public PaymentOrder markCompensated(Long paymentId, String reason) {
		PaymentOrder order = loadRequired(paymentId);
		order.markCompensated(reason, Instant.now());
		return paymentOrderRepository.saveAndFlush(order);
	}

	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public PaymentOrder markReconciliationRequired(Long paymentId, String reason) {
		PaymentOrder order = loadRequired(paymentId);
		order.markReconciliationRequired(reason, Instant.now());
		return paymentOrderRepository.saveAndFlush(order);
	}

	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public PaymentOrder markCanceled(Long paymentId, String reason) {
		PaymentOrder order = loadRequired(paymentId);
		order.markCanceled(reason, Instant.now());
		return paymentOrderRepository.saveAndFlush(order);
	}

	private PaymentOrder loadRequired(Long paymentId) {
		return paymentOrderRepository.findById(paymentId)
				.orElseThrow(() -> new PaymentNotFoundException("Payment not found: " + paymentId));
	}
}
