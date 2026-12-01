package com.jangys.payment;

import com.jangys.payment.gateway.PaymentGatewayClient;
import com.jangys.payment.gateway.PgApprovalResult;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

@TestConfiguration
public class ControllablePaymentGatewayConfig {

	@Bean
	@Primary
	public StubPaymentGatewayClient stubPaymentGatewayClient() {
		return new StubPaymentGatewayClient();
	}

	@FunctionalInterface
	public interface ApproveBehavior {
		PgApprovalResult execute(String idempotencyKey, String merchantId, String orderId, BigDecimal amount, String currency);
	}

	@FunctionalInterface
	public interface CancelBehavior {
		void execute(String idempotencyKey, String reason);
	}

	public static class StubPaymentGatewayClient implements PaymentGatewayClient {

		private final AtomicInteger approveCalls = new AtomicInteger();
		private final AtomicInteger cancelCalls = new AtomicInteger();
		private final AtomicReference<ApproveBehavior> approveBehavior = new AtomicReference<>();
		private final AtomicReference<CancelBehavior> cancelBehavior = new AtomicReference<>();

		public StubPaymentGatewayClient() {
			reset();
		}

		public void reset() {
			approveCalls.set(0);
			cancelCalls.set(0);
			approveBehavior.set((key, m, o, amt, cur) ->
					new PgApprovalResult("PG-TEST-" + key, Instant.now()));
			cancelBehavior.set((key, reason) -> {
			});
		}

		public void onApprove(ApproveBehavior behavior) {
			approveBehavior.set(behavior);
		}

		public void onCancel(CancelBehavior behavior) {
			cancelBehavior.set(behavior);
		}

		public int getApproveCalls() {
			return approveCalls.get();
		}

		public int getCancelCalls() {
			return cancelCalls.get();
		}

		@Override
		public PgApprovalResult approve(String idempotencyKey, String merchantId, String orderId, BigDecimal amount, String currency) {
			approveCalls.incrementAndGet();
			return approveBehavior.get().execute(idempotencyKey, merchantId, orderId, amount, currency);
		}

		@Override
		public void cancelByIdempotencyKey(String idempotencyKey, String reason) {
			cancelCalls.incrementAndGet();
			cancelBehavior.get().execute(idempotencyKey, reason);
		}
	}
}
