package com.jangys.payment.web;

import com.jangys.payment.domain.SettlementLedger;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record SettlementRunResponse(
		LocalDate settlementDate,
		int merchantCount,
		int totalPayments,
		List<MerchantSettlementItem> ledgers
) {
	public record MerchantSettlementItem(
			String merchantId,
			LocalDate settlementDate,
			int paymentCount,
			BigDecimal grossAmount,
			BigDecimal feeAmount,
			BigDecimal netAmount
	) {
		public static MerchantSettlementItem from(SettlementLedger ledger) {
			return new MerchantSettlementItem(
					ledger.getMerchantId(),
					ledger.getSettlementDate(),
					ledger.getPaymentCount(),
					ledger.getGrossAmount(),
					ledger.getFeeAmount(),
					ledger.getNetAmount()
			);
		}
	}

	public static SettlementRunResponse from(LocalDate date, int totalPayments, List<SettlementLedger> ledgers) {
		return new SettlementRunResponse(
				date,
				ledgers.size(),
				totalPayments,
				ledgers.stream().map(MerchantSettlementItem::from).toList()
		);
	}
}
