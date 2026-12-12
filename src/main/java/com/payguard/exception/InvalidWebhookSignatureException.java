package com.payguard.exception;

public class InvalidWebhookSignatureException extends RuntimeException {
    public InvalidWebhookSignatureException(String message, Throwable cause) {
        super(message, cause);
    }

    public InvalidWebhookSignatureException(String message) {
        super(message);
    }
}
