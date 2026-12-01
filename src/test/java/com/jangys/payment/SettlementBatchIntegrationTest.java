package com.jangys.payment;

import com.jangys.payment.ControllablePaymentGatewayConfig.StubPaymentGatewayClient;
import com.jangys.payment.domain.PaymentOrder;
import com.jangys.payment.domain.PaymentStatus;
import com.jangys.payment.repository.PaymentOrderRepository;
import com.jangys.payment.repository.SettlementLedgerRepository;
import com.jangys.payment.service.SettlementBatchService;
import com.jangys.payment.web.SettlementRunResponse;
import com.jangys.payment.web.SettlementRunResponse.MerchantSettlementItem;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Import(ControllablePaymentGatewayConfig.class)
class SettlementBatchIntegrationTest {

	@Autowired
	private PaymentOrderRepository paymentOrderRepository;

	@Autowired
	private SettlementLedgerRepository settlementLedgerRepository;

	@Autowired
	private SettlementBatchService settlementBatchService;

	@Autowired
	private StubPaymentGatewayClient stubGateway;

	@BeforeEach
	void setUp() {
		settlementLedgerRepository.deleteAll();
		paymentOrderRepository.deleteAll();
		stubGateway.reset();
	}

	@Test
	void aggregatesApprovedPaymentsPerMerchantAndIsIdempotentOnRerun() {
		LocalDate targetDate = LocalDate.of(2026, 12, 1);
		Instant inWindow1 = Instant.parse("2026-12-01T01:15:00Z");
		Instant inWindow2 = Instant.parse("2026-12-01T14:30:00Z");
		Instant previousDay = Instant.parse("2026-11-30T23:59:59Z");

		// Merchant A: 10,000 + 25,550 = 35,550.00 -> fee (2.5% HALF_UP) = 888.75 -> net = 34,661.25
		PaymentOrder a1 = PaymentOrder.reserve("s-a1", "h-a1", "MERCHANT-A", "O-1", new BigDecimal("10000.00"), "KRW", inWindow1);
		a1.markApproved("PG-A1", inWindow1);
		PaymentOrder a2 = PaymentOrder.reserve("s-a2", "h-a2", "MERCHANT-A", "O-2", new BigDecimal("25550.00"), "KRW", inWindow2);
		a2.markApproved("PG-A2", inWindow2);

		// Merchant B: 40,000.00 -> fee = 1,000.00 -> net = 39,000.00
		PaymentOrder b1 = PaymentOrder.reserve("s-b1", "h-b1", "MERCHANT-B", "O-3", new BigDecimal("40000.00"), "KRW", inWindow1);
		b1.markApproved("PG-B1", inWindow1);

		// Excluded: COMPENSATED on targetDate, APPROVED on previousDay
		PaymentOrder comp = PaymentOrder.reserve("s-comp", "h-comp", "MERCHANT-A", "O-4", new BigDecimal("99999.00"), "KRW", inWindow1);
		comp.markCompensated("PG timeout", inWindow1);
		PaymentOrder prev = PaymentOrder.reserve("s-prev", "h-prev", "MERCHANT-A", "O-5", new BigDecimal("50000.00"), "KRW", previousDay);
		prev.markApproved("PG-PREV", previousDay);

		paymentOrderRepository.saveAllAndFlush(java.util.List.of(a1, a2, b1, comp, prev));

		// First run
		SettlementRunResponse run1 = settlementBatchService.runDailySettlement(targetDate);
		assertThat(run1.merchantCount()).isEqualTo(2);
		assertThat(run1.totalPayments()).isEqualTo(3);

		MerchantSettlementItem itemA = run1.ledgers().get(0);
		assertThat(itemA.merchantId()).isEqualTo("MERCHANT-A");
		assertThat(itemA.paymentCount()).isEqualTo(2);
		assertThat(itemA.grossAmount()).isEqualByComparingTo("35550.00");
		assertThat(itemA.feeAmount()).isEqualByComparingTo("888.75");
		assertThat(itemA.netAmount()).isEqualByComparingTo("34661.25");

		MerchantSettlementItem itemB = run1.ledgers().get(1);
		assertThat(itemB.merchantId()).isEqualTo("MERCHANT-B");
		assertThat(itemB.paymentCount()).isEqualTo(1);
		assertThat(itemB.grossAmount()).isEqualByComparingTo("40000.00");
		assertThat(itemB.feeAmount()).isEqualByComparingTo("1000.00");
		assertThat(itemB.netAmount()).isEqualByComparingTo("39000.00");

		assertThat(paymentOrderRepository.findByIdempotencyKey("s-a1").orElseThrow().isSettled()).isTrue();
		assertThat(paymentOrderRepository.findByIdempotencyKey("s-prev").orElseThrow().isSettled()).isFalse();
		assertThat(paymentOrderRepository.findByIdempotencyKey("s-comp").orElseThrow().getStatus()).isEqualTo(PaymentStatus.COMPENSATED);

		// Second run on same date MUST be idempotent
		SettlementRunResponse run2 = settlementBatchService.runDailySettlement(targetDate);
		assertThat(settlementLedgerRepository.count()).isEqualTo(2L);
		assertThat(run2.totalPayments()).isEqualTo(3);
		assertThat(run2.ledgers().get(0).netAmount()).isEqualByComparingTo("34661.25");
	}
}
