package com.meetcode.problem.controller;

import com.meetcode.common.*;
import com.meetcode.problem.domain.ProblemModels.*;
import com.meetcode.problem.dto.response.ProblemResponses.*;
import com.meetcode.problem.service.*;
import jakarta.servlet.http.HttpServletRequest;
import java.util.*;
import org.springframework.web.bind.annotation.*;
import io.swagger.v3.oas.annotations.Operation;

@RestController
public class ProblemPublicController {
    private final ProblemQueryService queries;
    private final TaxonomyService taxonomy;
    public ProblemPublicController(ProblemQueryService queries,TaxonomyService taxonomy) { this.queries=queries; this.taxonomy=taxonomy; }
    static UUID requestId(HttpServletRequest request) { return (UUID)request.getAttribute(CorrelationIds.HEADER); }
    static void parameters(HttpServletRequest request,Set<String> allowed) {
        request.getParameterMap().forEach((name,values) -> {
            if(!allowed.contains(name) || !name.equals("skillId") && values.length!=1)
                throw ProblemRules.error(400,"VALIDATION_ERROR","Unsupported or repeated query parameter");
        });
    }
    @GetMapping("/api/v1/problems")
    @Operation(summary="Published catalog",description="Normalized title prefix; skillId filters match ANY. Stable publishedAt,desc or title,asc sort.")
    public ApiResponse<PageResponse<Summary>> list(@RequestParam(required=false) String q,
            @RequestParam(required=false) Difficulty difficulty,@RequestParam(name="skillId",required=false) List<String> skills,
            @RequestParam(required=false) Language language,@RequestParam(defaultValue="0") int page,
            @RequestParam(defaultValue="20") int size,@RequestParam(defaultValue="publishedAt,desc") String sort,HttpServletRequest request) {
        parameters(request,Set.of("q","difficulty","skillId","language","page","size","sort"));
        return ApiResponse.ok(queries.list(q,difficulty,skills==null?List.of():skills,language,page,size,sort),requestId(request));
    }
    @GetMapping("/api/v1/problems/{id}") @Operation(summary="Current committed public snapshot")
    public ApiResponse<Detail> detail(@PathVariable UUID id,HttpServletRequest request) {
        parameters(request,Set.of()); return ApiResponse.ok(queries.detail(id.toString()),requestId(request));
    }
    @GetMapping("/api/v1/problems/{id}/examples")
    public ApiResponse<List<Example>> examples(@PathVariable UUID id,HttpServletRequest request) {
        parameters(request,Set.of()); return ApiResponse.ok(queries.examples(id.toString()),requestId(request));
    }
    @GetMapping("/api/v1/problems/{id}/templates/{language}")
    public ApiResponse<Template> template(@PathVariable UUID id,@PathVariable Language language,HttpServletRequest request) {
        parameters(request,Set.of()); return ApiResponse.ok(queries.template(id.toString(),language),requestId(request));
    }
    @GetMapping("/api/v1/skills")
    public ApiResponse<List<Skill>> skills(HttpServletRequest request) {
        parameters(request,Set.of()); return ApiResponse.ok(taxonomy.list(false),requestId(request));
    }
}
