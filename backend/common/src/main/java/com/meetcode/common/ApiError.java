package com.meetcode.common;
public record ApiError(String code, String message, java.util.List<FieldError> details) { public ApiError { details = details == null ? java.util.List.of() : java.util.List.copyOf(details); } }
