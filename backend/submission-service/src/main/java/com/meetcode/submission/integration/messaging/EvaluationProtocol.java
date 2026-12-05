package com.meetcode.submission.integration.messaging;

import com.fasterxml.jackson.databind.*;
import com.meetcode.submission.config.SubmissionSettings;
import com.meetcode.submission.domain.SubmissionTypes.Status;
import com.meetcode.submission.integration.messaging.Events.*;
import com.meetcode.submission.service.SubmissionRules;
import java.util.*;
import org.springframework.amqp.core.Message;
import org.springframework.stereotype.Component;

@Component
public class EvaluationProtocol {
    public static final class Invalid extends RuntimeException { public Invalid() { super("Invalid evaluation protocol"); } }
    public record Delivery(String type,UUID eventId,UUID correlationId,UUID submissionId,UUID attemptId,Object event,String fingerprint) {
        @Override public String toString() { return "EvaluationDelivery[redacted]"; }
    }
    private final ObjectMapper mapper;private final SubmissionSettings settings;
    public EvaluationProtocol(ObjectMapper mapper,SubmissionSettings settings) {
        this.mapper=mapper.copy().enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS);this.settings=settings;
    }
    public String fingerprint(Object value) {
        try { return SubmissionRules.hash(mapper.writeValueAsBytes(value)); }
        catch(Exception failure) { throw new Invalid(); }
    }
    public Delivery decode(Message message) {
        try {
            var properties=message.getMessageProperties();String type=properties.getReceivedRoutingKey();
            if(message.getBody().length>settings.maxEventBytes() || !"application/json".equals(properties.getContentType())
                    || !Set.of(Events.STARTED,Events.COMPLETED).contains(type) || !type.equals(properties.getType())
                    || properties.getHeaders().keySet().stream().anyMatch(key -> key.startsWith("__Type"))) throw new Invalid();
            Object event;UUID id,correlation,submission,attempt;int schema;
            if(type.equals(Events.STARTED)) {
                Started value=mapper.readValue(message.getBody(),Started.class);event=value;schema=value.schemaVersion();
                id=value.eventId();correlation=value.correlationId();submission=value.submissionId();attempt=value.attemptId();
                if(value.startedAt()==null) throw new Invalid();
            } else {
                Completed value=mapper.readValue(message.getBody(),Completed.class);validate(value);
                // Normalize optional per-case order before payload and result fingerprinting.
                value=new Completed(value.schemaVersion(),value.eventId(),value.correlationId(),value.submissionId(),value.attemptId(),value.verdict(),value.passedTestCases(),value.totalTestCases(),value.executionTimeMs(),value.memoryUsedKb(),value.completedAt(),value.failureCode(),value.caseResults().stream().sorted(Comparator.comparingInt(CaseResult::caseIndex)).toList());
                event=value;schema=value.schemaVersion();id=value.eventId();correlation=value.correlationId();submission=value.submissionId();attempt=value.attemptId();
            }
            if(schema!=1 || id==null || correlation==null || submission==null || attempt==null
                    || !id.toString().equals(properties.getMessageId()) || !correlation.toString().equals(properties.getCorrelationId())) throw new Invalid();
            return new Delivery(type,id,correlation,submission,attempt,event,fingerprint(List.of(type,event)));
        } catch(Invalid invalid) { throw invalid; }
        catch(Exception malformed) { throw new Invalid(); }
    }
    private static void metric(Long value,long maximum) { if(value!=null && (value<0 || value>maximum)) throw new Invalid(); }
    public static void validate(Completed event) {
        if(event.verdict()==null || !event.verdict().terminal() || event.completedAt()==null) throw new Invalid();
        Integer passed=event.passedTestCases(),total=event.totalTestCases();
        if((passed==null)!=(total==null) || passed!=null && (passed<0 || total<0 || total>100 || passed>total)) throw new Invalid();
        if(event.verdict()==Status.ACCEPTED && (total==null || total<1 || !passed.equals(total))) throw new Invalid();
        if(event.verdict()==Status.WRONG_ANSWER && (total==null || total<1 || passed>=total)) throw new Invalid();
        if((event.verdict()==Status.SYSTEM_ERROR)!=(event.failureCode()!=null)) throw new Invalid();
        metric(event.executionTimeMs(),600000);metric(event.memoryUsedKb(),8388608);
        if(event.caseResults().size()>100) throw new Invalid();Set<Integer> indices=new HashSet<>();
        for(var item:event.caseResults()) {
            if(item.caseIndex()<0 || item.caseIndex()>99 || total!=null && item.caseIndex()>=total || !indices.add(item.caseIndex())
                    || item.visibility()==null || item.verdict()==null || !item.verdict().terminal()) throw new Invalid();
            metric(item.executionTimeMs(),600000);metric(item.memoryUsedKb(),8388608);
        }
    }
    private record ResultIdentity(Status verdict,Integer passed,Integer total,Long runtime,Long memory,Object failure,List<CaseResult> cases) {}
    public String resultFingerprint(Completed value) {
        return fingerprint(new ResultIdentity(value.verdict(),value.passedTestCases(),value.totalTestCases(),value.executionTimeMs(),value.memoryUsedKb(),value.failureCode(),value.caseResults()));
    }
}
