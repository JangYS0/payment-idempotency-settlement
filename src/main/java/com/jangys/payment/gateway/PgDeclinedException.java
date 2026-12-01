package com.jangys.payment.gateway;

public class PgDeclinedException extends RuntimeException {

	public PgDeclinedException(String message) {
		super(message);
	}
}
