package com.meetcode.problem.service;

import com.meetcode.problem.domain.ProblemModels.*;
import com.meetcode.problem.exception.ApiException;
import com.meetcode.problem.dto.response.ProblemResponses.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class ProblemRulesTest {
    private Content content(Map<Language,String> templates) {
        return new Content("Original sum","Read stdin and print a sum.","a <= 100",Difficulty.EASY,List.of("math"),
                List.of(Language.JAVA),templates,1000,256,ComparisonMode.EXACT);
    }
    @Test void revisionAndInputBoundsAreStrict() {
        assertThat(ProblemRules.revision("\"12\"")).isEqualTo(12);
        assertThatThrownBy(() -> ProblemRules.revision(null)).isInstanceOfSatisfying(ApiException.class,e -> assertThat(e.status()).isEqualTo(428));
        assertThatThrownBy(() -> ProblemRules.revision("12")).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> ProblemRules.page(-1,20,100)).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> ProblemRules.text("<script>alert(1)</script>",32768,true)).isInstanceOf(ApiException.class);
        assertThat(ProblemRules.slug(" Original-Sum ")).isEqualTo("original-sum");
    }
    @Test void publishNeedsAnExactLanguageTemplateSet() {
        assertThatThrownBy(() -> ProblemRules.validate(content(Map.of()),true)).isInstanceOfSatisfying(ApiException.class,e -> assertThat(e.status()).isEqualTo(422));
        assertThatCode(() -> ProblemRules.validate(content(Map.of(Language.JAVA,"class Main {}")),true)).doesNotThrowAnyException();
    }
    @Test void explicitPublicDtoCannotSerializePrivateManifestFields() throws Exception {
        var dto=new Detail(UUID.randomUUID().toString(),"original-sum",3,"Original sum","Statement","Constraints",
                Difficulty.EASY,List.of(new SkillSnapshot("math","Math",Tier.INTERMEDIATE)),List.of(Language.JAVA),1000,256,
                List.of(new Example("1 2","3",null)));
        var json=new ObjectMapper().findAndRegisterModules().writeValueAsString(dto);
        assertThat(json).doesNotContain("HIDDEN","inputKey","outputKey","Sha256","testCaseId","hiddenCount","token");
    }
}
