package com.meetcode.problem.service;

import com.meetcode.problem.domain.ProblemModels.*;
import com.meetcode.problem.exception.ApiException;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class ProblemRules {
    private ProblemRules() {}
    public static ApiException error(int status, String code, String message) { return new ApiException(status, code, message); }
    public static String slug(String value) {
        String canonical = value.strip().toLowerCase(Locale.ROOT);
        if (canonical.length() > 100 || !canonical.matches("[a-z0-9]+(?:-[a-z0-9]+)*"))
            throw error(400,"VALIDATION_ERROR","Invalid slug");
        return canonical;
    }
    public static String normalize(String value) { return value.strip().toLowerCase(Locale.ROOT).replaceAll("\s+", " "); }
    public static String prefixUpperBound(String prefix) {
        int[] points=prefix.codePoints().toArray();
        for(int index=points.length-1;index>=0;index--) {
            if(points[index]<Character.MAX_CODE_POINT) {
                points[index]++;
                return new String(points,0,index+1);
            }
        }
        return null;
    }
    public static void text(String value, int maxBytes, boolean required) {
        if (value == null || required && value.isBlank() || value.getBytes(StandardCharsets.UTF_8).length > maxBytes)
            throw error(400,"VALIDATION_ERROR","Invalid text length");
        if (value.matches("(?is).*<\s*/?\s*[a-z!][^>]*>.*") || value.toLowerCase(Locale.ROOT).contains("javascript:"))
            throw error(400,"VALIDATION_ERROR","Executable markup is not supported");
    }
    public static void validate(Content content, boolean publishing) {
        text(content.title(), 640, true);
        if (content.title().codePointCount(0,content.title().length()) > 160) throw error(400,"VALIDATION_ERROR","Title too long");
        text(content.statement(),32768,true); text(content.constraints(),8192,false);
        if (content.difficulty() == null || content.comparisonMode() == null || content.timeLimitMs()<100 || content.timeLimitMs()>10000
                || content.memoryLimitMb()<32 || content.memoryLimitMb()>1024
                || content.skillIds().size()>10 || content.skillIds().isEmpty()
                || new HashSet<>(content.skillIds()).size()!=content.skillIds().size()
                || content.languages().isEmpty() || new HashSet<>(content.languages()).size()!=content.languages().size())
            throw error(400,"VALIDATION_ERROR","Invalid problem configuration");
        for (String id : content.skillIds()) if (!id.matches("[a-z0-9]+(?:-[a-z0-9]+)*")) throw error(400,"VALIDATION_ERROR","Invalid skill ID");
        for (var entry : content.templates().entrySet()) {
            if (!content.languages().contains(entry.getKey()) || entry.getValue()==null || entry.getValue().getBytes(StandardCharsets.UTF_8).length>16384)
                throw error(400,"VALIDATION_ERROR","Invalid language template");
        }
        if (publishing && (!content.templates().keySet().equals(new HashSet<>(content.languages()))
                || content.templates().values().stream().anyMatch(String::isBlank)))
            throw error(422,"PUBLICATION_INVALID","Every language requires a starter template");
    }
    public static long revision(String header) {
        if (header == null) throw error(428,"PRECONDITION_REQUIRED","If-Match revision is required");
        if (!header.matches("\"[1-9][0-9]*\"")) throw error(400,"VALIDATION_ERROR","If-Match must be a quoted positive revision");
        try { return Long.parseLong(header.substring(1, header.length()-1)); }
        catch (NumberFormatException invalid) { throw error(400,"VALIDATION_ERROR","Invalid revision"); }
    }
    public static void page(int page, int size, int max) {
        if (page<0 || size<1 || size>max) throw error(400,"VALIDATION_ERROR","Invalid pagination bounds");
    }
}
