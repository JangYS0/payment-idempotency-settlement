package com.jangys.payment;

import com.jangys.payment.ControllablePaymentGatewayConfig.StubPaymentGatewayClient;
import com.jangys.payment.domain.PaymentStatus;
import com.jangys.payment.exception.IdempotencyConflictException;
import com.jangys.payment.gateway.PgApprovalResult;
import com.jangys.payment.gateway.PgTimeoutException;
import com.jangys.payment.repository.PaymentOrderRepository;
import com.jangys.payment.repository.SettlementLedgerRepository;
import com.jangys.payment.service.PaymentApprovalService;
import com.jangys.payment.web.PaymentApproveRequest;
import com.jangys.payment.web.PaymentResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@Import(ControllablePaymentGatewayConfig.class)
class PaymentConcurrencyIntegrationTest {

	@Autowired
	private PaymentApprovalService paymentApprovalService;

	@Autowired
	private PaymentOrderRepository paymentOrderRepository;

	@Autowired
	private SettlementLedgerRepository settlementLedgerRepository;

	@Autowired
	private StubPaymentGatewayClient stubGateway;

	@Autowired
	private WebApplicationContext wac;

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		mockMvc = MockMvcBuilders.webAppContextSetup(wac).build();
		settlementLedgerRepository.deleteAll();
		paymentOrderRepository.deleteAll();
		stubGateway.reset();
	}

	@Test
	void concurrentDuplicateRequestsExecutePgApprovalExactlyOnce() throws Exception {
		int threadCount = 16;
		String idempotencyKey = "idem-concurrent-001";
		PaymentApproveRequest request = new PaymentApproveRequest(
				"M-WOORI-01",
				"ORD-20261201-001",
				new BigDecimal("59000.00"),
				"KRW"
		);

		stubGateway.onApprove((key, m, o, amt, cur) -> {
			try {
				Thread.sleep(60L);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
			return new PgApprovalResult("PG-ONCE-" + key, Instant.now());
		});

		CountDownLatch ready = new CountDownLatch(threadCount);
		CountDownLatch start = new CountDownLatch(1);
		ExecutorService pool = Executors.newFixedThreadPool(threadCount);
		List<Future<PaymentResponse>> futures = new ArrayList<>();

		try {
			for (int i = 0; i < threadCount; i++) {
				Callable<PaymentResponse> task = () -> {
					ready.countDown();
					assertThat(start.await(5, TimeUnit.SECONDS)).isTrue();
					return paymentApprovalService.approve(idempotencyKey, request);
				};
				futures.add(pool.submit(task));
			}

			assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
			start.countDown();

			List<PaymentResponse> responses = new ArrayList<>();
			for (Future<PaymentResponse> f : futures) {
				responses.add(f.get(10, TimeUnit.SECONDS));
			}

			assertThat(stubGateway.getApproveCalls()).isEqualTo(1);
			assertThat(paymentOrderRepository.count()).isEqualTo(1L);
			assertThat(responses).hasSize(threadCount);
			assertThat(responses).allSatisfy(r -> {
				assertThat(r.status()).isEqualTo(PaymentStatus.APPROVED);
				assertThat(r.pgTransactionId()).isEqualTo("PG-ONCE-" + idempotencyKey);
			});
			assertThat(responses.stream().filter(r -> !r.replayed()).count()).isEqualTo(1);
			assertThat(responses.stream().filter(PaymentResponse::replayed).count()).isEqualTo(threadCount - 1);
		} finally {
			pool.shutdownNow();
		}
	}

	@Test
	void sameIdempotencyKeyWithDifferentPayloadThrows409Conflict() throws Exception {
		String key = "idem-conflict-001";
		PaymentApproveRequest original = new PaymentApproveRequest(
				"M-KCP-01",
				"ORD-CONFLICT-1",
				new BigDecimal("50000.00"),
				"KRW"
		);
		PaymentApproveRequest tampered = new PaymentApproveRequest(
				"M-KCP-01",
				"ORD-CONFLICT-1",
				new BigDecimal("99000.00"),
				"KRW"
		);

		PaymentResponse first = paymentApprovalService.approve(key, original);
		assertThat(first.status()).isEqualTo(PaymentStatus.APPROVED);

		assertThatThrownBy(() -> paymentApprovalService.approve(key, tampered))
				.isInstanceOf(IdempotencyConflictException.class);

		mockMvc.perform(post("/api/v1/payments")
						.header("Idempotency-Key", key)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"merchantId":"M-KCP-01","orderId":"ORD-CONFLICT-1","amount":99000.00,"currency":"KRW"}
								"""))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.title").value("Idempotency-Key Payload Conflict"));
	}

	@Test
	void pgTimeoutTriggersAutomaticNetCancelCompensation() {
		String key = "idem-timeout-cancel-001";
		stubGateway.onApprove((k, m, o, amt, cur) -> {
			throw new PgTimeoutException("Read timed out waiting for PG approval response");
		});

		PaymentResponse response = paymentApprovalService.approve(
				key,
				new PaymentApproveRequest("M-KCP-02", "ORD-TO-1", new BigDecimal("120000.00"), "KRW")
		);

		assertThat(response.status()).isEqualTo(PaymentStatus.COMPENSATED);
		assertThat(response.pgTransactionId()).isNull();
		assertThat(response.failureReason()).contains("Net-canceled after PG timeout");
		assertThat(stubGateway.getApproveCalls()).isEqualTo(1);
		assertThat(stubGateway.getCancelCalls()).isEqualTo(1);
	}

	@Test
	void pgTimeoutAndNetCancelFailureMarksReconciliationRequired() {
		String key = "idem-timeout-recon-001";
		stubGateway.onApprove((k, m, o, amt, cur) -> {
			throw new PgTimeoutException("PG read timeout");
		});
		stubGateway.onCancel((k, reason) -> {
			throw new IllegalStateException("PG cancel endpoint returned 503");
		});

		PaymentResponse response = paymentApprovalService.approve(
				key,
				new PaymentApproveRequest("M-KCP-03", "ORD-TO-2", new BigDecimal("250000.00"), "KRW")
		);

		assertThat(response.status()).isEqualTo(PaymentStatus.RECONCILIATION_REQUIRED);
		assertThat(response.failureReason()).contains("Net-cancel failed after 2 attempts");
		assertThat(stubGateway.getCancelCalls()).isEqualTo(2);
	}

	@Test
	void restApiSupportsIdempotentReplayAndLookup() throws Exception {
		String body = """
				{"merchantId":"M-TW-01","orderId":"ORD-REST-100","amount":33500.00,"currency":"KRW"}
				""";

		mockMvc.perform(post("/api/v1/payments")
						.header("Idempotency-Key", "idem-rest-100")
						.contentType(MediaType.APPLICATION_JSON)
						.content(body))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("APPROVED"))
				.andExpect(jsonPath("$.replayed").value(false));

		mockMvc.perform(post("/api/v1/payments")
						.header("Idempotency-Key", "idem-rest-100")
						.contentType(MediaType.APPLICATION_JSON)
						.content(body))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("APPROVED"))
				.andExpect(jsonPath("$.replayed").value(true));

		Long savedId = paymentOrderRepository.findByIdempotencyKey("idem-rest-100").orElseThrow().getId();
		mockMvc.perform(get("/api/v1/payments/{id}", savedId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.orderId").value("ORD-REST-100"));
	}
}
