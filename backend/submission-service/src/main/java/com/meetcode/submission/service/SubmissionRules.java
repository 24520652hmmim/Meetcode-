package com.meetcode.submission.service;

import com.meetcode.submission.config.SubmissionSettings;
import com.meetcode.submission.dto.SubmissionDtos.Create;
import com.meetcode.submission.exception.ApiException;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.HexFormat;

public final class SubmissionRules {
    private SubmissionRules() {}
    public static String hash(byte[] bytes) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); }
        catch(NoSuchAlgorithmException impossible) { throw new IllegalStateException("SHA-256 unavailable"); }
    }
    public static void validate(Create request,SubmissionSettings settings,String key) {
        if(request.problemId()==null || request.problemId().isBlank() || request.problemId().length()>256 || request.problemId().codePoints().anyMatch(Character::isISOControl) || request.language()==null)
            throw new ApiException(400,"VALIDATION_ERROR","Invalid submission fields");
        String source=request.sourceCode();
        if(source==null || source.isBlank() || source.indexOf(0)>=0 || !StandardCharsets.UTF_8.newEncoder().canEncode(source))
            throw new ApiException(400,"VALIDATION_ERROR","Source must be nonblank valid Unicode without NUL");
        if(source.getBytes(StandardCharsets.UTF_8).length>settings.maxSourceBytes()) throw new ApiException(413,"SOURCE_TOO_LARGE","Source exceeds configured byte limit");
        if(key!=null && (key.isEmpty() || key.length()>128 || !key.chars().allMatch(c -> c>=33 && c<=126)))
            throw new ApiException(400,"VALIDATION_ERROR","Invalid Idempotency-Key");
    }
    public static void page(int page,int size) {
        if(page<0 || size<1 || size>100) throw new ApiException(400,"VALIDATION_ERROR","Invalid pagination bounds");
    }
}
