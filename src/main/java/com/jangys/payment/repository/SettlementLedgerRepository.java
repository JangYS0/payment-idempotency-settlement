package com.jangys.payment.repository;

import com.jangys.payment.domain.SettlementLedger;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface SettlementLedgerRepository extends JpaRepository<SettlementLedger, Long> {

	Optional<SettlementLedger> findByMerchantIdAndSettlementDate(String merchantId, LocalDate settlementDate);

	List<SettlementLedger> findBySettlementDateOrderByMerchantIdAsc(LocalDate settlementDate);
}
