package com.meetcode.recommendation.exception;
public class ApiException extends RuntimeException {private final int status;private final String code;
public ApiException(int status,String code,String safeMessage){super(safeMessage);if(status<400||status>599)throw new IllegalArgumentException("Invalid error status");this.status=status;this.code=code;}
public int status(){return status;} public String code(){return code;}}
