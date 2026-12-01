package com.jangys.payment.exception;

public class PaymentInProgressException extends RuntimeException {

	public PaymentInProgressException(String message) {
		super(message);
	}
}
