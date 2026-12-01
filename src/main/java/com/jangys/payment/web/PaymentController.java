package com.jangys.payment.web;

import com.jangys.payment.service.PaymentApprovalService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/api/v1/payments")
public class PaymentController {

	private final PaymentApprovalService paymentApprovalService;

	public PaymentController(PaymentApprovalService paymentApprovalService) {
		this.paymentApprovalService = paymentApprovalService;
	}

	@PostMapping
	public ResponseEntity<PaymentResponse> approve(
			@RequestHeader("Idempotency-Key") @NotBlank String idempotencyKey,
			@Valid @RequestBody PaymentApproveRequest request
	) {
		return ResponseEntity.ok(paymentApprovalService.approve(idempotencyKey.trim(), request));
	}

	@GetMapping("/{paymentId}")
	public ResponseEntity<PaymentResponse> getPayment(@PathVariable Long paymentId) {
		return ResponseEntity.ok(paymentApprovalService.getPayment(paymentId));
	}

	@PostMapping("/{paymentId}/cancel")
	public ResponseEntity<PaymentResponse> cancel(
			@PathVariable Long paymentId,
			@RequestParam(defaultValue = "Customer requested cancellation") String reason
	) {
		return ResponseEntity.ok(paymentApprovalService.cancel(paymentId, reason));
	}
}
