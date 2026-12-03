package io.kestra.plugin.lambda;

import lombok.Getter;

@Getter
public class LambdaApiException extends RuntimeException {
    private final int statusCode;

    public LambdaApiException(int statusCode, String message, Throwable cause) {
        super(message, cause);
        this.statusCode = statusCode;
    }

    public boolean isNotFound() {
        return statusCode == 404;
    }
}
