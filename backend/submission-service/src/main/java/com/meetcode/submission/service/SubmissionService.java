package com.meetcode.submission.service;

import com.meetcode.submission.config.SubmissionSettings;
import com.meetcode.submission.dto.SubmissionDtos.*;
import com.meetcode.submission.integration.problem.ProblemMetadataClient;
import com.meetcode.submission.integration.battle.BattleAdmissionClient;
import com.meetcode.submission.domain.SubmissionTypes.*;
import com.meetcode.submission.repository.SubmissionRepository;
import com.meetcode.submission.exception.ApiException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class SubmissionService {
    private final BattleAdmissionClient battles;
    private final SubmissionSettings settings;private final SubmissionRepository submissions;
    private final SubmissionAcceptanceWriter writer;private final ProblemMetadataClient problems;private final ObjectMapper mapper;private final io.micrometer.core.instrument.MeterRegistry metrics;
    public SubmissionService(SubmissionSettings settings,SubmissionRepository submissions,SubmissionAcceptanceWriter writer,ProblemMetadataClient problems,ObjectMapper mapper,io.micrometer.core.instrument.MeterRegistry metrics,BattleAdmissionClient battles) {
        this.settings=settings;this.submissions=submissions;this.writer=writer;this.problems=problems;this.mapper=mapper;this.metrics=metrics;this.battles=battles;
    }
    private record Fingerprint(String problemId,String language,String sourceSha256,UUID battleId) {}
    public Accepted create(UUID user,Create request,String key,UUID correlation) {
        try {
            Accepted result=createInternal(user,request,key,correlation);
            metrics.counter("meetcode.submission.acceptance.responses","outcome","accepted").increment();return result;
        } catch(RuntimeException failure) {
            metrics.counter("meetcode.submission.acceptance.responses","outcome","rejected").increment();throw failure;
        }
    }
    private Accepted createInternal(UUID user,Create request,String key,UUID correlation) {
        SubmissionRules.validate(request,settings,key);
        String sourceHash=SubmissionRules.hash(request.sourceCode().getBytes(StandardCharsets.UTF_8));String fingerprint;
        try { fingerprint=SubmissionRules.hash(mapper.writeValueAsBytes(new Fingerprint(request.problemId(),request.language().name(),sourceHash,request.battleId()))); }
        catch(java.io.IOException impossible) { throw new IllegalStateException("Fingerprint serialization failed"); }
        var existing=submissions.replay(user,key);if(existing.isPresent()) return SubmissionAcceptanceWriter.replay(existing.get(),fingerprint);
        if (request.battleId()!=null) {
            com.meetcode.common.BattleContract.Admission admission;
            try { admission=battles.authorize(user,request); }
            catch (ApiException failure) {
                var winner=submissions.replay(user,key);
                if (winner.isPresent()) return SubmissionAcceptanceWriter.replay(winner.get(),fingerprint);
                throw failure;
            }
            var pinned=admission.problem();
            var metadata=new Metadata(pinned.id(),pinned.version(),Difficulty.valueOf(pinned.difficulty()),
                    pinned.skillIds(),pinned.languages().stream().map(Language::valueOf).toList(),
                    pinned.timeLimitMs(),pinned.memoryLimitMb());
            return writer.accept(user,request,metadata,key,fingerprint,sourceHash,correlation,admission.deadline());
        }
        Metadata metadata;
        try { metadata=problems.resolve(request.problemId()); }
        catch(ApiException failure) {
            var winner=submissions.replay(user,key);if(winner.isPresent()) return SubmissionAcceptanceWriter.replay(winner.get(),fingerprint);
            throw failure;
        }
        if(!metadata.languages().contains(request.language())) throw new ApiException(422,"LANGUAGE_NOT_ENABLED","Language is not enabled for this problem");
        return writer.accept(user,request,metadata,key,fingerprint,sourceHash,correlation,null);
    }
}
