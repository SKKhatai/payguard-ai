package com.delta.payguard.exception;

public class ImbalancedLedgerException extends RuntimeException {
    public ImbalancedLedgerException(String message) {
        super(message);
    }
}
