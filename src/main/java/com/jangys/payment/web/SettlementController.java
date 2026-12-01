package com.jangys.payment.web;

import com.jangys.payment.service.SettlementBatchService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/settlements")
public class SettlementController {

	private final SettlementBatchService settlementBatchService;

	public SettlementController(SettlementBatchService settlementBatchService) {
		this.settlementBatchService = settlementBatchService;
	}

	@PostMapping("/run")
	public ResponseEntity<SettlementRunResponse> runDailySettlement(
			@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date
	) {
		return ResponseEntity.ok(settlementBatchService.runDailySettlement(date));
	}

	@GetMapping
	public ResponseEntity<SettlementRunResponse> getLedgers(
			@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date
	) {
		return ResponseEntity.ok(settlementBatchService.getLedgers(date));
	}
}
