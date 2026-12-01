package com.jangys.payment.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(
		name = "settlement_ledgers",
		uniqueConstraints = {
				@UniqueConstraint(name = "uk_settlement_merchant_date", columnNames = {"merchant_id", "settlement_date"})
		}
)
public class SettlementLedger {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "merchant_id", nullable = false, length = 64, updatable = false)
	private String merchantId;

	@Column(name = "settlement_date", nullable = false, updatable = false)
	private LocalDate settlementDate;

	@Column(name = "payment_count", nullable = false)
	private int paymentCount;

	@Column(name = "gross_amount", nullable = false, precision = 19, scale = 2)
	private BigDecimal grossAmount;

	@Column(name = "fee_amount", nullable = false, precision = 19, scale = 2)
	private BigDecimal feeAmount;

	@Column(name = "net_amount", nullable = false, precision = 19, scale = 2)
	private BigDecimal netAmount;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected SettlementLedger() {
	}

	public SettlementLedger(
			String merchantId,
			LocalDate settlementDate,
			int paymentCount,
			BigDecimal grossAmount,
			BigDecimal feeAmount,
			BigDecimal netAmount,
			Instant createdAt
	) {
		this.merchantId = merchantId;
		this.settlementDate = settlementDate;
		this.paymentCount = paymentCount;
		this.grossAmount = grossAmount;
		this.feeAmount = feeAmount;
		this.netAmount = netAmount;
		this.createdAt = createdAt;
	}

	public void accumulate(int addedCount, BigDecimal addedGross, BigDecimal addedFee, BigDecimal addedNet) {
		this.paymentCount += addedCount;
		this.grossAmount = this.grossAmount.add(addedGross);
		this.feeAmount = this.feeAmount.add(addedFee);
		this.netAmount = this.netAmount.add(addedNet);
	}

	public Long getId() { return id; }
	public String getMerchantId() { return merchantId; }
	public LocalDate getSettlementDate() { return settlementDate; }
	public int getPaymentCount() { return paymentCount; }
	public BigDecimal getGrossAmount() { return grossAmount; }
	public BigDecimal getFeeAmount() { return feeAmount; }
	public BigDecimal getNetAmount() { return netAmount; }
	public Instant getCreatedAt() { return createdAt; }
}
