package com.tuandatswe.memora.processor.indexing;

public class NonRetryableIndexingException extends RuntimeException {

    public NonRetryableIndexingException(String message) {
        super(message);
    }

    public NonRetryableIndexingException(String message, Throwable cause) {
        super(message, cause);
    }
}
