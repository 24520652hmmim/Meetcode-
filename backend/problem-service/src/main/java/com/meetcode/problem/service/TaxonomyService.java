package com.meetcode.problem.service;

import com.meetcode.problem.domain.ProblemModels.*;
import com.meetcode.problem.dto.request.ProblemRequests.*;
import com.meetcode.problem.dto.response.ProblemResponses.Skill;
import java.time.Clock;
import java.util.*;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.*;
import org.springframework.data.mongodb.core.query.*;
import org.springframework.stereotype.Service;

@Service
public class TaxonomyService {
    private final MongoTemplate mongo;
    private final Clock clock;
    public TaxonomyService(MongoTemplate mongo, Clock clock) { this.mongo=mongo; this.clock=clock; }
    private Skill dto(SkillTag tag) { return new Skill(tag.id(),tag.label(),tag.tier(),tag.active()); }
    public List<Skill> list(boolean admin) {
        Query query=new Query().with(Sort.by("tier","label","_id")).limit(1000);
        if(!admin) query.addCriteria(Criteria.where("active").is(true));
        return mongo.find(query,SkillTag.class).stream().map(this::dto).toList();
    }
    public Skill create(CreateSkill request) {
        if(mongo.estimatedCount(SkillTag.class)>=1000) throw ProblemRules.error(422,"TAXONOMY_LIMIT_REACHED","Maximum local taxonomy size reached");
        String id=ProblemRules.slug(request.id()); ProblemRules.text(request.label(),320,true);
        var now=clock.instant();
        return dto(mongo.insert(new SkillTag(id,request.label().strip(),request.tier(),true,1,now,now)));
    }
    public Skill patch(String id, PatchSkill request) {
        ProblemRules.text(request.label(),320,true);
        var tag=mongo.findAndModify(Query.query(Criteria.where("_id").is(id)),new Update()
                .set("label",request.label().strip()).set("tier",request.tier()).set("updatedAt",clock.instant()),
                FindAndModifyOptions.options().returnNew(true),SkillTag.class);
        if(tag==null) throw ProblemRules.error(404,"SKILL_NOT_FOUND","Skill not found");
        return dto(tag);
    }
    public void deactivate(String id) {
        if(mongo.updateFirst(Query.query(Criteria.where("_id").is(id)),new Update().set("active",false)
                .set("updatedAt",clock.instant()),SkillTag.class).getMatchedCount()==0)
            throw ProblemRules.error(404,"SKILL_NOT_FOUND","Skill not found");
    }
    public List<SkillSnapshot> activeSnapshots(List<String> ids) {
        List<SkillSnapshot> result=new ArrayList<>();
        for(String id:ids) {
            SkillTag tag=mongo.findById(id,SkillTag.class);
            if(tag==null || !tag.active()) throw ProblemRules.error(422,"PUBLICATION_INVALID","Every selected skill must be active");
            result.add(new SkillSnapshot(tag.id(),tag.label(),tag.tier()));
        }
        return List.copyOf(result);
    }
}
