package com.shortlist.common.exceptions;

import java.time.Instant;
import org.springframework.http.HttpStatus;

public record ApiError(String message, int status, Instant timestamp) {

    public static ApiError of(HttpStatus httpStatus, String message) {
        return new ApiError(message, httpStatus.value(), Instant.now());
    }
}
