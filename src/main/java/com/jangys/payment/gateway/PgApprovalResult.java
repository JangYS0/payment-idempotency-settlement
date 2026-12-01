package com.jangys.payment.gateway;

import java.time.Instant;

public record PgApprovalResult(String pgTransactionId, Instant approvedAt) {
}
