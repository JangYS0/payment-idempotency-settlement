package com.jangys.payment.service;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;

public final class RequestFingerprint {

	private RequestFingerprint() {
	}

	public static String sha256(String merchantId, String orderId, BigDecimal amount, String currency) {
		String canonical = merchantId.trim()
				+ "|" + orderId.trim()
				+ "|" + amount.stripTrailingZeros().toPlainString()
				+ "|" + currency.trim().toUpperCase(Locale.ROOT);
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256")
					.digest(canonical.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(digest);
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("SHA-256 algorithm unavailable", e);
		}
	}
}
