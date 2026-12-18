package com.meetcode.problem.service;

import com.meetcode.common.PageResponse;
import com.meetcode.problem.domain.ProblemModels.*;
import com.meetcode.problem.dto.request.ProblemRequests.Candidates;
import com.meetcode.problem.dto.response.ProblemResponses.*;
import com.meetcode.problem.repository.ProblemStore;
import com.meetcode.problem.storage.ArtifactStorage;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.query.*;
import org.springframework.stereotype.Service;

@Service
public class ProblemQueryService {
    private final ProblemStore store;
    private final ArtifactStorage artifacts;
    private final PublicProblemCache cache;
    public ProblemQueryService(ProblemStore store,ArtifactStorage artifacts,PublicProblemCache cache) { this.store=store; this.artifacts=artifacts; this.cache=cache; }
    public Problem current(String id) {
        Problem problem=store.require(id);
        if(problem.lifecycle()!=Lifecycle.PUBLISHED || problem.publishedVersion()==null
                || !problem.committedVersions().contains(problem.publishedVersion()))
            throw ProblemRules.error(404,"PROBLEM_NOT_FOUND","Published problem not found");
        return problem;
    }
    public Detail detail(String id) {
        Problem problem=current(id); long version=problem.publishedVersion();
        String key=cache.key(id,version,"detail");
        var cached=cache.get(key,Detail.class).filter(dto -> dto.id().equals(id) && dto.version()==version);
        if(cached.isPresent()) return cached.get();
        ProblemVersion snapshot=store.version(problem,version); Content c=snapshot.content();
        Detail detail=new Detail(id,problem.slug(),version,c.title(),c.statement(),c.constraints(),c.difficulty(),snapshot.skills(),c.languages(),c.timeLimitMs(),c.memoryLimitMb(),examples(snapshot));
        cache.put(key,detail); return detail;
    }
    private List<Example> examples(ProblemVersion snapshot) {
        return snapshot.manifest().stream().filter(item -> item.visibility()==Visibility.PUBLIC).map(item -> new Example(
                ArtifactStorage.utf8(artifacts.read(item.inputKey(),item.inputSha256(),item.inputBytes())),
                ArtifactStorage.utf8(artifacts.read(item.outputKey(),item.outputSha256(),item.outputBytes())),item.publicExplanation())).toList();
    }
    public record ExampleList(List<Example> items) {}
    public List<Example> examples(String id) {
        Problem problem=current(id); long version=problem.publishedVersion(); String key=cache.key(id,version,"examples");
        var cached=cache.get(key,ExampleList.class); if(cached.isPresent()) return cached.get().items();
        var result=examples(store.version(problem,version)); cache.put(key,new ExampleList(result)); return result;
    }
    public Template template(String id,Language language) {
        Problem problem=current(id); long version=problem.publishedVersion(); String key=cache.key(id,version,"template:"+language);
        var cached=cache.get(key,Template.class); if(cached.isPresent()) return cached.get();
        String code=store.version(problem,version).content().templates().get(language);
        if(code==null) throw ProblemRules.error(404,"TEMPLATE_NOT_FOUND","Language not enabled for this problem");
        var result=new Template(id,version,language,code); cache.put(key,result); return result;
    }
    public PageResponse<Summary> list(String q,Difficulty difficulty,List<String> skills,Language language,int page,int size,String sort) {
        ProblemRules.page(page,size,100); if(q!=null && q.length()>100) throw ProblemRules.error(400,"VALIDATION_ERROR","Search prefix too long");
        if(skills.size()>20 || skills.stream().anyMatch(id -> !id.matches("[a-z0-9]+(?:-[a-z0-9]+)*"))) throw ProblemRules.error(400,"VALIDATION_ERROR","Invalid skill filters");
        Criteria criteria=Criteria.where("lifecycle").is(Lifecycle.PUBLISHED);
        if(q!=null && !q.isBlank()) { String prefix=ProblemRules.normalize(q); var range=criteria.and("publicSummary.normalizedTitle").gte(prefix); String upper=ProblemRules.prefixUpperBound(prefix); if(upper!=null) range.lt(upper); }
        if(difficulty!=null) criteria.and("publicSummary.difficulty").is(difficulty);
        if(!skills.isEmpty()) criteria.and("publicSummary.skillIds").in(skills);
        if(language!=null) criteria.and("publicSummary.languages").is(language);
        Sort order=switch(sort) {
            case "publishedAt,desc" -> Sort.by(Sort.Order.desc("publishedAt"),Sort.Order.asc("_id"));
            case "title,asc" -> Sort.by(Sort.Order.asc("publicSummary.normalizedTitle"),Sort.Order.asc("_id"));
            default -> throw ProblemRules.error(400,"VALIDATION_ERROR","Unsupported sort");
        };
        Query query=Query.query(criteria).with(order); long total=store.count(query);
        List<Summary> items=store.list(query.skip((long)page*size).limit(size)).stream().map(p -> new Summary(p.id(),p.slug(),p.publishedVersion(),p.publicSummary().title(),p.publicSummary().difficulty(),p.publicSummary().skillIds(),p.publicSummary().languages(),p.publishedAt())).toList();
        return PageResponse.of(items,page,size,total);
    }
    public SubmissionMetadata submission(String id) {
        Problem p=current(id); var v=store.version(p,p.publishedVersion()); var c=v.content();
        return new SubmissionMetadata(id,v.version(),c.difficulty(),c.skillIds(),c.languages(),c.timeLimitMs(),c.memoryLimitMb());
    }
    public EvaluationData evaluation(String id,long version) {
        return evaluationData(store.version(store.require(id),version), false);
    }
    public EvaluationData preview(String id,long version) {
        var problem=current(id);
        if(problem.publishedVersion()!=version)
            throw ProblemRules.error(409,"PROBLEM_VERSION_CHANGED","Reload the problem to run its current version");
        return evaluationData(store.version(problem,version), true);
    }
    private EvaluationData evaluationData(ProblemVersion v,boolean publicOnly) {
        var c=v.content();
        return new EvaluationData(v.problemId(),v.version(),c.comparisonMode(),c.timeLimitMs(),c.memoryLimitMb(),c.languages(),v.checksum(),v.manifest().stream()
                .filter(item -> !publicOnly || item.visibility()==Visibility.PUBLIC)
                .map(item -> new WorkerCase(item.testCaseId(),item.visibility(),item.order(),item.inputSha256(),item.outputSha256(),item.inputBytes(),item.outputBytes())).toList());
    }
    public byte[] artifact(String id,long version,String caseId,String kind) {
        if(!Set.of("input","output").contains(kind)) throw ProblemRules.error(400,"VALIDATION_ERROR","Invalid artifact kind");
        var v=store.version(store.require(id),version);
        var item=v.manifest().stream().filter(c -> c.testCaseId().equals(caseId)).findFirst()
                .orElseThrow(() -> ProblemRules.error(404,"TEST_CASE_NOT_FOUND","Test case not found in version"));
        return kind.equals("input")?artifacts.read(item.inputKey(),item.inputSha256(),item.inputBytes()):artifacts.read(item.outputKey(),item.outputSha256(),item.outputBytes());
    }
    public CandidatePage candidates(Candidates request) {
        ProblemRules.page(request.page(),request.size(),50);
        if(request.skillIds().size()>20 || request.skillIds().stream().anyMatch(id -> !id.matches("[a-z0-9]+(?:-[a-z0-9]+)*"))) throw ProblemRules.error(400,"VALIDATION_ERROR","Invalid candidate filters");
        var skills=request.skillIds().stream().distinct().sorted().toList();
        var difficulties=request.difficulties().stream().distinct().sorted().toList();
        Criteria criteria=Criteria.where("lifecycle").is(Lifecycle.PUBLISHED);
        if(!skills.isEmpty()) criteria.and("publicSummary.skillIds").in(skills);
        if(!difficulties.isEmpty()) criteria.and("publicSummary.difficulty").in(difficulties);
        Query query=Query.query(criteria).with(Sort.by(Sort.Order.desc("publishedAt"),Sort.Order.asc("_id")));
        long total=store.count(query); var items=store.list(query.skip((long)request.page()*request.size()).limit(request.size())).stream()
                .filter(ProblemQueryService::published).map(ProblemQueryService::candidate).toList();
        String canonical=skills+"|"+difficulties+"|"+request.page()+"|"+request.size()+"|"+items.stream().map(i -> i.problemId()+":"+i.problemVersion()).toList();
        var metadata=com.meetcode.common.PageMetadata.of(request.page(),request.size(),total);
        return new CandidatePage(items,metadata.page(),metadata.size(),metadata.totalElements(),metadata.totalPages(),metadata.hasNext(),metadata.hasPrevious(),ArtifactStorage.checksum(canonical.getBytes(StandardCharsets.UTF_8)));
    }

    public List<Candidate> validateCandidates(List<UUID> ids) {
        Query query = Query.query(Criteria.where("_id").in(ids.stream().map(UUID::toString).toList())
                .and("lifecycle").is(Lifecycle.PUBLISHED));
        return store.list(query.limit(50)).stream().filter(ProblemQueryService::published)
                .map(ProblemQueryService::candidate).toList();
    }

    private static boolean published(Problem problem) {
        return problem.publishedVersion() != null && problem.publicSummary() != null
                && problem.committedVersions().contains(problem.publishedVersion());
    }

    private static Candidate candidate(Problem p) {
        return new Candidate(p.id(), p.publishedVersion(), p.publicSummary().title(), p.publicSummary().difficulty(),
                p.publicSummary().skillIds(), p.publicSummary().languages(), p.publishedAt());
    }
}
