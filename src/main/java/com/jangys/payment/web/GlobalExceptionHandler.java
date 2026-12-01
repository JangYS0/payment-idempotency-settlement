package com.jangys.payment.web;

import com.jangys.payment.exception.IdempotencyConflictException;
import com.jangys.payment.exception.PaymentInProgressException;
import com.jangys.payment.exception.PaymentNotFoundException;
import jakarta.validation.ConstraintViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalExceptionHandler {

	@ExceptionHandler(IdempotencyConflictException.class)
	public ProblemDetail handleIdempotencyConflict(IdempotencyConflictException ex) {
		ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage());
		pd.setTitle("Idempotency-Key Payload Conflict");
		return pd;
	}

	@ExceptionHandler(PaymentInProgressException.class)
	public ProblemDetail handleInProgress(PaymentInProgressException ex) {
		ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage());
		pd.setTitle("Payment Request In Progress");
		return pd;
	}

	@ExceptionHandler(PaymentNotFoundException.class)
	public ProblemDetail handleNotFound(PaymentNotFoundException ex) {
		ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
		pd.setTitle("Payment Not Found");
		return pd;
	}

	@ExceptionHandler(IllegalStateException.class)
	public ProblemDetail handleIllegalState(IllegalStateException ex) {
		ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(422), ex.getMessage());
		pd.setTitle("Invalid Payment State Transition");
		return pd;
	}

	@ExceptionHandler({MethodArgumentNotValidException.class, MissingRequestHeaderException.class, ConstraintViolationException.class})
	public ProblemDetail handleBadRequest(Exception ex) {
		ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
		pd.setTitle("Invalid Payment Request");
		return pd;
	}
}
