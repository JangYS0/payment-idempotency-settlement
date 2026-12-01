package com.jangys.payment.service;

import com.jangys.payment.domain.PaymentOrder;
import com.jangys.payment.domain.PaymentStatus;
import com.jangys.payment.domain.SettlementLedger;
import com.jangys.payment.repository.PaymentOrderRepository;
import com.jangys.payment.repository.SettlementLedgerRepository;
import com.jangys.payment.web.SettlementRunResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Decoupled daily settlement batch that scans unsettled APPROVED payments within [D 00:00Z, D+1 00:00Z)
 * using composite index idx_payment_status_settled_approved_at and produces idempotent per-merchant ledgers.
 */
@Service
public class SettlementBatchService {

	private final PaymentOrderRepository paymentOrderRepository;
	private final SettlementLedgerRepository settlementLedgerRepository;
	private final BigDecimal feeRate;
	private final int pageSize;

	public SettlementBatchService(
			PaymentOrderRepository paymentOrderRepository,
			SettlementLedgerRepository settlementLedgerRepository,
			@Value("${payment.settlement.fee-rate:0.025}") BigDecimal feeRate,
			@Value("${payment.settlement.page-size:100}") int pageSize
	) {
		this.paymentOrderRepository = paymentOrderRepository;
		this.settlementLedgerRepository = settlementLedgerRepository;
		this.feeRate = feeRate;
		this.pageSize = Math.max(1, pageSize);
	}

	@Transactional
	public SettlementRunResponse runDailySettlement(LocalDate settlementDate) {
		Instant fromInclusive = settlementDate.atStartOfDay(ZoneOffset.UTC).toInstant();
		Instant toExclusive = settlementDate.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
		Instant now = Instant.now();

		Map<String, MerchantAccumulator> accumulators = new LinkedHashMap<>();

		while (true) {
			Page<PaymentOrder> page = paymentOrderRepository
					.findByStatusAndSettledFalseAndApprovedAtGreaterThanEqualAndApprovedAtLessThanOrderByIdAsc(
							PaymentStatus.APPROVED,
							fromInclusive,
							toExclusive,
							PageRequest.of(0, pageSize)
					);
			if (page.isEmpty()) {
				break;
			}
			for (PaymentOrder order : page.getContent()) {
				accumulators.computeIfAbsent(order.getMerchantId(), ignored -> new MerchantAccumulator())
						.add(order.getAmount());
				order.markSettled(now);
			}
			paymentOrderRepository.saveAllAndFlush(page.getContent());
		}

		if (!accumulators.isEmpty()) {
			for (Map.Entry<String, MerchantAccumulator> entry : accumulators.entrySet()) {
				String merchantId = entry.getKey();
				MerchantAccumulator acc = entry.getValue();
				BigDecimal gross = acc.grossAmount.setScale(2, RoundingMode.HALF_UP);
				BigDecimal fee = gross.multiply(feeRate).setScale(2, RoundingMode.HALF_UP);
				BigDecimal net = gross.subtract(fee);

				SettlementLedger ledger = settlementLedgerRepository
						.findByMerchantIdAndSettlementDate(merchantId, settlementDate)
						.map(existing -> {
							existing.accumulate(acc.count, gross, fee, net);
							return existing;
						})
						.orElseGet(() -> new SettlementLedger(
								merchantId,
								settlementDate,
								acc.count,
								gross,
								fee,
								net,
								now
						));
				settlementLedgerRepository.save(ledger);
			}
		}

		List<SettlementLedger> ledgers = settlementLedgerRepository.findBySettlementDateOrderByMerchantIdAsc(settlementDate);
		int totalPayments = ledgers.stream().mapToInt(SettlementLedger::getPaymentCount).sum();
		return SettlementRunResponse.from(settlementDate, totalPayments, ledgers);
	}

	@Transactional(readOnly = true)
	public SettlementRunResponse getLedgers(LocalDate settlementDate) {
		List<SettlementLedger> ledgers = settlementLedgerRepository.findBySettlementDateOrderByMerchantIdAsc(settlementDate);
		int totalPayments = ledgers.stream().mapToInt(SettlementLedger::getPaymentCount).sum();
		return SettlementRunResponse.from(settlementDate, totalPayments, ledgers);
	}

	private static final class MerchantAccumulator {
		private int count = 0;
		private BigDecimal grossAmount = BigDecimal.ZERO;

		void add(BigDecimal amount) {
			count++;
			grossAmount = grossAmount.add(amount);
		}
	}
}
