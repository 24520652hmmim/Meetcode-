package com.meetcode.problem.service;

import com.fasterxml.jackson.databind.*;
import com.meetcode.problem.config.ProblemSettings;
import com.meetcode.problem.domain.ProblemModels.*;
import com.meetcode.problem.dto.response.ProblemResponses.Published;
import com.meetcode.problem.repository.ProblemStore;
import com.meetcode.problem.storage.ArtifactStorage;
import java.time.Clock;
import java.util.*;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;

@Service @PreAuthorize("hasRole('ADMIN')")
public class ProblemPublishingService {
    private final ProblemStore store;
    private final TaxonomyService taxonomy;
    private final ArtifactStorage artifacts;
    private final ProblemSettings settings;
    private final ObjectMapper canonical;
    private final Clock clock;
    private final PublicProblemCache cache;
    public ProblemPublishingService(ProblemStore store,TaxonomyService taxonomy,ArtifactStorage artifacts,
            ProblemSettings settings,ObjectMapper mapper,Clock clock,PublicProblemCache cache) {
        this.store=store; this.taxonomy=taxonomy; this.artifacts=artifacts; this.settings=settings;
        this.canonical=mapper.copy().configure(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS,true);
        this.clock=clock; this.cache=cache;
    }
    private record ChecksumSource(String problemId,long version,Content content,List<SkillSnapshot> skills,List<ManifestItem> manifest) {}
    private ProblemVersion prepare(Problem problem,long revision) {
        Content content=problem.draft().content(); ProblemRules.validate(content,true);
        var skills=taxonomy.activeSnapshots(content.skillIds());
        var ids=problem.draft().testCaseIds();
        if(ids.size()>settings.maxTestCases() || new HashSet<>(ids).size()!=ids.size())
            throw ProblemRules.error(422,"PUBLICATION_INVALID","Invalid test case manifest");
        List<ManifestItem> manifest=new ArrayList<>(); long bytes=0,publicBytes=0; boolean visible=false,hidden=false;
        for(int order=0;order<ids.size();order++) {
            var metadata=store.testCase(ids.get(order));
            if(!metadata.problemId().equals(problem.id())) throw ProblemRules.error(422,"PUBLICATION_INVALID","Invalid test ownership");
            byte[] input=artifacts.read(metadata.inputKey(),metadata.inputSha256(),metadata.inputBytes());
            byte[] output=artifacts.read(metadata.outputKey(),metadata.outputSha256(),metadata.outputBytes());
            bytes+=input.length+output.length;
            if(metadata.visibility()==Visibility.PUBLIC) {
                visible=true; publicBytes+=input.length+output.length;
                if(metadata.publicExplanation()!=null) publicBytes+=metadata.publicExplanation().getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
            } else hidden=true;
            manifest.add(new ManifestItem(metadata.id(),metadata.visibility(),order,metadata.inputKey(),metadata.outputKey(),
                    metadata.inputSha256(),metadata.outputSha256(),metadata.inputBytes(),metadata.outputBytes(),metadata.publicExplanation()));
        }
        if(!visible || !hidden || bytes>settings.maxVersionBytes() || publicBytes>65536)
            throw ProblemRules.error(422,"PUBLICATION_INVALID","Publication requires bounded public and hidden test cases");
        try {
            String checksum=ArtifactStorage.checksum(canonical.writeValueAsBytes(new ChecksumSource(problem.id(),revision,content,skills,manifest)));
            return new ProblemVersion(problem.id()+":"+revision,problem.id(),revision,content,List.copyOf(skills),List.copyOf(manifest),clock.instant(),checksum);
        } catch(java.io.IOException invalid) { throw new IllegalStateException("Snapshot serialization failed"); }
    }
    public Published publish(String id,long revision) {
        Problem before=store.require(id);
        if(before.committedVersions().contains(revision)) return new Published(id,revision,before.draftRevision(),store.version(before,revision).checksum());
        if(before.lifecycle()==Lifecycle.ARCHIVED || before.draftRevision()!=revision)
            throw ProblemRules.error(409,"STALE_PROBLEM_REVISION","Problem revision changed or problem archived");
        if(before.committedVersions().size()>=settings.maxVersions()) throw ProblemRules.error(422,"VERSION_LIMIT_REACHED","Maximum committed versions reached");
        ProblemVersion snapshot=store.prepared(id,revision);
        if(snapshot==null) {
            snapshot=prepare(before,revision);
            try { store.prepare(snapshot); }
            catch(DuplicateKeyException race) { snapshot=store.prepared(id,revision); }
        }
        if(snapshot==null || !snapshot.content().equals(before.draft().content())
                || !snapshot.manifest().stream().map(ManifestItem::testCaseId).toList().equals(before.draft().testCaseIds()))
            throw ProblemRules.error(409,"PREPARED_VERSION_CONFLICT","Prepared snapshot does not match draft");
        for(var item:snapshot.manifest()) {
            artifacts.read(item.inputKey(),item.inputSha256(),item.inputBytes());
            artifacts.read(item.outputKey(),item.outputSha256(),item.outputBytes());
        }
        Content c=snapshot.content();
        try {
            Problem committed=store.mutate(id,revision,new Update().set("lifecycle",Lifecycle.PUBLISHED)
                    .set("publishedVersion",revision).set("publishedAt",clock.instant())
                    .set("publicSummary",new PublicSummary(c.title(),ProblemRules.normalize(c.title()),c.difficulty(),c.skillIds(),c.languages()))
                    .addToSet("committedVersions",revision));
            cache.evict(id,before.publishedVersion());
            return new Published(id,revision,committed.draftRevision(),snapshot.checksum());
        } catch(com.meetcode.problem.exception.ApiException conflict) {
            Problem latest=store.require(id);
            if(latest.committedVersions().contains(revision)) return new Published(id,revision,latest.draftRevision(),store.version(latest,revision).checksum());
            throw conflict;
        }
    }
}
