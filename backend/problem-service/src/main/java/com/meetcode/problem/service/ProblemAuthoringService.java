package com.meetcode.problem.service;

import com.meetcode.problem.domain.ProblemModels.*;
import com.meetcode.problem.dto.request.ProblemRequests.*;
import com.meetcode.problem.dto.response.ProblemResponses.*;
import com.meetcode.problem.repository.ProblemStore;
import com.meetcode.problem.storage.ArtifactStorage;
import com.meetcode.problem.config.ProblemSettings;
import java.time.Clock;
import java.util.*;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.query.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service @PreAuthorize("hasRole('ADMIN')")
public class ProblemAuthoringService {
    private final ProblemStore store;
    private final TaxonomyService taxonomy;
    private final ArtifactStorage artifacts;
    private final ProblemSettings settings;
    private final Clock clock;
    private final PublicProblemCache cache;
    public ProblemAuthoringService(ProblemStore store,TaxonomyService taxonomy,ArtifactStorage artifacts,
            ProblemSettings settings,Clock clock,PublicProblemCache cache) {
        this.store=store; this.taxonomy=taxonomy; this.artifacts=artifacts; this.settings=settings; this.clock=clock; this.cache=cache;
    }
    public static AdminProblem dto(Problem problem) {
        Content c=problem.draft().content();
        return new AdminProblem(problem.id(),problem.slug(),problem.lifecycle(),problem.draftRevision(),
                new DraftContent(c.title(),c.statement(),c.constraints(),c.difficulty(),c.skillIds(),c.languages(),c.templates(),c.timeLimitMs(),c.memoryLimitMb(),c.comparisonMode()),
                problem.draft().testCaseIds(),problem.publishedVersion(),problem.createdAt(),problem.updatedAt());
    }
    public AdminProblem create(Create request) {
        Content content=request.content(); ProblemRules.validate(content,false); taxonomy.activeSnapshots(content.skillIds());
        var now=clock.instant();
        return dto(store.insert(new Problem(UUID.randomUUID().toString(),ProblemRules.slug(request.slug()),Lifecycle.DRAFT,1,
                new Draft(content,List.of()),null,List.of(),null,now,now,null,null)));
    }
    private Problem editable(String id,long revision) {
        Problem problem=store.require(id);
        if(problem.lifecycle()==Lifecycle.ARCHIVED || problem.draftRevision()!=revision)
            throw ProblemRules.error(409,"STALE_PROBLEM_REVISION","Problem revision changed or problem archived");
        return problem;
    }
    public AdminProblem detail(String id) { return dto(store.require(id)); }
    public com.meetcode.common.PageResponse<AdminProblem> list(int page,int size) {
        ProblemRules.page(page,size,100);
        Query query=new Query().with(Sort.by(Sort.Order.desc("updatedAt"),Sort.Order.asc("_id")));
        long total=store.count(query);
        return com.meetcode.common.PageResponse.of(store.list(query.skip((long)page*size).limit(size)).stream().map(ProblemAuthoringService::dto).toList(),page,size,total);
    }
    public AdminProblem patch(String id,long revision,Patch patch) {
        Problem old=editable(id,revision); Content next=patch.apply(old.draft().content()); ProblemRules.validate(next,false);
        if(patch.skillIds()!=null) taxonomy.activeSnapshots(next.skillIds());
        return dto(store.mutate(id,revision,new Update().set("draft",new Draft(next,old.draft().testCaseIds()))));
    }
    public void archive(String id,long revision) {
        Problem old=editable(id,revision);
        store.mutate(id,revision,new Update().set("lifecycle",Lifecycle.ARCHIVED).set("archivedAt",clock.instant()));
        cache.evict(old.id(),old.publishedVersion());
    }
    public AttachedCase attach(String id,long revision,Visibility visibility,MultipartFile input,MultipartFile output,String explanation) {
        Problem old=editable(id,revision);
        if(old.draft().testCaseIds().size()>=settings.maxTestCases()) throw ProblemRules.error(422,"PUBLICATION_INVALID","Maximum test case count reached");
        TestCaseMetadata metadata=artifacts.upload(id,visibility,input,output,explanation);
        store.insertCase(metadata);
        List<String> ids=new ArrayList<>(old.draft().testCaseIds()); ids.add(metadata.id());
        Problem changed=store.mutate(id,revision,new Update().set("draft.testCaseIds",ids));
        return new AttachedCase(metadata.id(),metadata.visibility(),changed.draftRevision());
    }
    public void detach(String id,String caseId,long revision) {
        Problem old=editable(id,revision); List<String> ids=new ArrayList<>(old.draft().testCaseIds());
        if(!ids.remove(caseId)) throw ProblemRules.error(404,"TEST_CASE_NOT_FOUND","Test case not found in draft");
        store.mutate(id,revision,new Update().set("draft.testCaseIds",ids));
        // Immutable bytes/metadata may still be referenced by committed versions: never delete here.
    }
}
