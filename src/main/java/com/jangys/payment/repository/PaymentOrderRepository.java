package com.jangys.payment.repository;

import com.jangys.payment.domain.PaymentOrder;
import com.jangys.payment.domain.PaymentStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Optional;

public interface PaymentOrderRepository extends JpaRepository<PaymentOrder, Long> {

	Optional<PaymentOrder> findByIdempotencyKey(String idempotencyKey);

	/**
	 * Backed by composite index idx_payment_status_settled_approved_at (status, settled, approved_at)
	 * so daily settlement batch scans only unsettled approved rows within the target date window.
	 */
	Page<PaymentOrder> findByStatusAndSettledFalseAndApprovedAtGreaterThanEqualAndApprovedAtLessThanOrderByIdAsc(
			PaymentStatus status,
			Instant fromInclusive,
			Instant toExclusive,
			Pageable pageable
	);
}
