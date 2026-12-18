package com.meetcode.problem.migration;

import com.meetcode.problem.domain.ProblemModels.*;
import com.meetcode.problem.storage.ArtifactStorage;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import org.bson.Document;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.Sort.Direction;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.mongodb.core.query.*;
import org.springframework.stereotype.Component;

@Component @ConditionalOnProperty(name="meetcode.problem.migrations-enabled",havingValue="true")
public class ProblemMigrations implements ApplicationRunner {
    private final MongoTemplate mongo;
    public ProblemMigrations(MongoTemplate mongo) { this.mongo=mongo; }
    @Override public void run(ApplicationArguments arguments) { migrate(); }
    public void migrate() {
        try {
            String definition=new String(getClass().getResourceAsStream("/mongo/V0001__problem_catalog.txt").readAllBytes(),StandardCharsets.UTF_8);
            String checksum=ArtifactStorage.checksum(definition.getBytes(StandardCharsets.UTF_8));
            Document applied=mongo.getCollection("schema_migrations").find(new Document("_id","V0001")).first();
            if(applied!=null && !checksum.equals(applied.getString("checksum"))) throw new IllegalStateException("Problem migration checksum conflict");
            for(String collection:List.of("problems","problem_versions","tags","test_case_metadata"))
                if(!mongo.collectionExists(collection)) {
                    try { mongo.createCollection(collection); }
                    catch(org.springframework.dao.DataAccessException race) { if(!mongo.collectionExists(collection)) throw race; }
                }
            mongo.indexOps(Problem.class).ensureIndex(new Index().on("slug",Direction.ASC).unique().named("uq_problem_slug"));
            mongo.indexOps(Problem.class).ensureIndex(new Index().on("lifecycle",Direction.ASC).on("publicSummary.difficulty",Direction.ASC).on("publishedAt",Direction.DESC).on("_id",Direction.ASC).named("catalog_difficulty"));
            mongo.indexOps(Problem.class).ensureIndex(new Index().on("lifecycle",Direction.ASC).on("publicSummary.skillIds",Direction.ASC).on("publishedAt",Direction.DESC).on("_id",Direction.ASC).named("catalog_skill"));
            mongo.indexOps(Problem.class).ensureIndex(new Index().on("lifecycle",Direction.ASC).on("publicSummary.normalizedTitle",Direction.ASC).on("_id",Direction.ASC).named("catalog_title_prefix"));
            mongo.indexOps(Problem.class).ensureIndex(new Index().on("lifecycle",Direction.ASC).on("publishedAt",Direction.DESC).on("_id",Direction.ASC).named("catalog_published"));
            mongo.indexOps(ProblemVersion.class).ensureIndex(new Index().on("problemId",Direction.ASC).on("version",Direction.ASC).unique().named("uq_problem_version"));
            mongo.indexOps(TestCaseMetadata.class).ensureIndex(new Index().on("problemId",Direction.ASC).named("cases_problem"));
            mongo.indexOps(SkillTag.class).ensureIndex(new Index().on("active",Direction.ASC).on("tier",Direction.ASC).on("label",Direction.ASC).named("tags_active_tier_label"));
            if(applied!=null) return;
            String[] tiers={"FUNDAMENTAL:array,string,sorting","INTERMEDIATE:hash-table,math,depth-first-search,breadth-first-search,binary-search,two-pointers",
                    "ADVANCED:dynamic-programming,divide-and-conquer,backtracking,game-theory,trie,union-find,segment-tree,quickselect"};
            for(String group:tiers) {
                String[] parts=group.split(":");
                for(String id:parts[1].split(",")) {
                    String label=Arrays.stream(id.split("-")).map(word -> Character.toUpperCase(word.charAt(0))+word.substring(1)).collect(java.util.stream.Collectors.joining(" "));
                    mongo.upsert(Query.query(Criteria.where("_id").is(id)),new Update().setOnInsert("label",label)
                            .setOnInsert("tier",Tier.valueOf(parts[0])).setOnInsert("active",true).setOnInsert("taxonomyVersion",1)
                            .setOnInsert("createdAt",Instant.now()).setOnInsert("updatedAt",Instant.now()),SkillTag.class);
                }
            }
            mongo.getCollection("schema_migrations").updateOne(new Document("_id","V0001"),new Document("$setOnInsert",new Document("version",1).append("checksum",checksum).append("appliedAt",new Date())),new com.mongodb.client.model.UpdateOptions().upsert(true));
        } catch(Exception failure) { throw new IllegalStateException("Problem catalog migration failed; inspect index/checksum conflicts without dropping data",failure); }
    }
}
