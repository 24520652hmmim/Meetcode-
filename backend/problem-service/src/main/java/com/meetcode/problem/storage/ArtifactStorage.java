package com.meetcode.problem.storage;

import com.meetcode.problem.config.ProblemSettings;
import com.meetcode.problem.domain.ProblemModels.*;
import com.meetcode.problem.integration.ObjectStorage;
import com.meetcode.problem.service.ProblemRules;
import java.io.*;
import java.nio.*;
import java.nio.charset.*;
import java.security.*;
import java.time.Clock;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class ArtifactStorage {
    private final ObjectStorage storage;
    private final ProblemSettings settings;
    private final Clock clock;
    public ArtifactStorage(ObjectStorage storage,ProblemSettings settings,Clock clock) {
        this.storage=storage; this.settings=settings; this.clock=clock;
    }
    public static String checksum(byte[] value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value)); }
        catch(NoSuchAlgorithmException impossible) { throw new IllegalStateException("SHA-256 unavailable"); }
    }
    public static String utf8(byte[] bytes) {
        try { return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString(); }
        catch(CharacterCodingException invalid) { throw ProblemRules.error(400,"VALIDATION_ERROR","Test data must be valid UTF-8 text"); }
    }
    private byte[] uploadBytes(MultipartFile file) {
        if(file==null || file.getSize()>settings.maxTestFileBytes()) throw ProblemRules.error(413,"UPLOAD_TOO_LARGE","Test file exceeds configured limit");
        try(var stream=file.getInputStream()) {
            byte[] bytes=stream.readNBytes(settings.maxTestFileBytes()+1);
            if(bytes.length>settings.maxTestFileBytes()) throw ProblemRules.error(413,"UPLOAD_TOO_LARGE","Test file exceeds configured limit");
            String text=utf8(bytes);
            if(text.indexOf(0)>=0) throw ProblemRules.error(400,"VALIDATION_ERROR","NUL bytes are not accepted");
            return bytes;
        } catch(IOException failure) { throw ProblemRules.error(503,"STORAGE_UNAVAILABLE","Test upload could not be read"); }
    }
    public TestCaseMetadata upload(String problemId,Visibility visibility,MultipartFile input,MultipartFile output,String explanation) {
        if(visibility==null) throw ProblemRules.error(400,"VALIDATION_ERROR","Visibility required");
        if(explanation!=null) ProblemRules.text(explanation,4096,false);
        if(visibility==Visibility.HIDDEN && explanation!=null && !explanation.isBlank())
            throw ProblemRules.error(400,"VALIDATION_ERROR","Explanations are public-only");
        byte[] in=uploadBytes(input),out=uploadBytes(output);
        String id=UUID.randomUUID().toString();
        // Preserve the existing Phase 01 bucket policy's testcases/ prefix.
        String prefix="testcases/problems/"+problemId+"/cases/"+id+"/";
        try {
            storage.put(prefix+"input.txt",new ByteArrayInputStream(in),in.length);
            storage.put(prefix+"expected.txt",new ByteArrayInputStream(out),out.length);
        } catch(Exception failure) { throw ProblemRules.error(503,"STORAGE_UNAVAILABLE","Private artifact storage unavailable"); }
        return new TestCaseMetadata(id,problemId,visibility,prefix+"input.txt",prefix+"expected.txt",checksum(in),checksum(out),in.length,out.length,
                visibility==Visibility.PUBLIC?explanation:null,clock.instant());
    }
    public byte[] read(String key,String digest,long expectedLength) {
        if(expectedLength<0 || expectedLength>settings.maxTestFileBytes()) throw ProblemRules.error(503,"ARTIFACT_INTEGRITY_ERROR","Artifact integrity check failed");
        try(var input=storage.get(key)) {
            byte[] bytes=input.readNBytes(settings.maxTestFileBytes()+1);
            if(bytes.length!=expectedLength || !MessageDigest.isEqual(checksum(bytes).getBytes(StandardCharsets.US_ASCII),digest.getBytes(StandardCharsets.US_ASCII)))
                throw ProblemRules.error(503,"ARTIFACT_INTEGRITY_ERROR","Artifact integrity check failed");
            return bytes;
        } catch(com.meetcode.problem.exception.ApiException safe) { throw safe; }
        catch(Exception failure) { throw ProblemRules.error(503,"STORAGE_UNAVAILABLE","Private artifact storage unavailable"); }
    }
}
