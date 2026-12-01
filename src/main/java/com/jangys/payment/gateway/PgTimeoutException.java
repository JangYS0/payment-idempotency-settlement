package com.jangys.payment.gateway;

public class PgTimeoutException extends RuntimeException {

	public PgTimeoutException(String message) {
		super(message);
	}

	public PgTimeoutException(String message, Throwable cause) {
		super(message, cause);
	}
}
