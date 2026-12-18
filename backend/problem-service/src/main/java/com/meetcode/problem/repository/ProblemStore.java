package com.meetcode.problem.repository;

import com.meetcode.problem.domain.ProblemModels.*;
import com.meetcode.problem.service.ProblemRules;
import java.time.Instant;
import java.util.*;
import org.springframework.data.mongodb.core.*;
import org.springframework.data.mongodb.core.query.*;
import org.springframework.stereotype.Repository;

@Repository
public class ProblemStore {
    private final MongoTemplate mongo;
    public ProblemStore(MongoTemplate mongo) { this.mongo = mongo; }
    public Problem require(String id) {
        Problem problem = mongo.findById(id,Problem.class);
        if (problem==null) throw ProblemRules.error(404,"PROBLEM_NOT_FOUND","Problem not found");
        return problem;
    }
    public Problem insert(Problem problem) { return mongo.insert(problem); }
    public Problem mutate(String id, long revision, Update update) {
        Problem result = mongo.findAndModify(Query.query(Criteria.where("_id").is(id).and("draftRevision").is(revision)
                .and("lifecycle").ne(Lifecycle.ARCHIVED)), update.inc("draftRevision",1).set("updatedAt",Instant.now()),
                FindAndModifyOptions.options().returnNew(true), Problem.class);
        if (result==null) {
            require(id);
            throw ProblemRules.error(409,"STALE_PROBLEM_REVISION","Problem revision changed or problem archived");
        }
        return result;
    }
    public ProblemVersion version(Problem problem, long version) {
        if (!problem.committedVersions().contains(version)) throw ProblemRules.error(404,"VERSION_NOT_FOUND","Version not found");
        ProblemVersion result = prepared(problem.id(),version);
        if (result==null) throw ProblemRules.error(503,"STORAGE_UNAVAILABLE","Committed snapshot unavailable");
        return result;
    }
    public ProblemVersion prepared(String id,long version) { return mongo.findById(id+":"+version,ProblemVersion.class); }
    public void prepare(ProblemVersion version) { mongo.insert(version); }
    public TestCaseMetadata testCase(String id) {
        var result = mongo.findById(id,TestCaseMetadata.class);
        if(result==null) throw ProblemRules.error(503,"STORAGE_UNAVAILABLE","Test metadata unavailable");
        return result;
    }
    public void insertCase(TestCaseMetadata metadata) { mongo.insert(metadata); }
    public List<Problem> list(Query query) { return mongo.find(query,Problem.class); }
    public long count(Query query) { return mongo.count(Query.of(query).skip(-1).limit(-1),Problem.class); }
}
