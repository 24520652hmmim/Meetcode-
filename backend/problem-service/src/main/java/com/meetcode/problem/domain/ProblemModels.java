package com.meetcode.problem.domain;

import java.time.Instant;
import java.util.*;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

public final class ProblemModels {
    private ProblemModels() {}
    public enum Lifecycle { DRAFT, PUBLISHED, ARCHIVED }
    public enum Difficulty { EASY, MEDIUM, HARD }
    public enum Language { PYTHON, CPP, JAVA }
    public enum ComparisonMode { EXACT, TRIM_TRAILING_WHITESPACE }
    public enum Visibility { PUBLIC, HIDDEN }
    public enum Tier { FUNDAMENTAL, INTERMEDIATE, ADVANCED }

    public record Content(String title, String statement, String constraints, Difficulty difficulty,
            List<String> skillIds, List<Language> languages, Map<Language,String> templates,
            int timeLimitMs, int memoryLimitMb, ComparisonMode comparisonMode) {
        public Content {
            skillIds = List.copyOf(skillIds); languages = List.copyOf(languages);
            templates = Map.copyOf(templates);
        }
    }
    public record Draft(Content content, List<String> testCaseIds) {
        public Draft { testCaseIds = List.copyOf(testCaseIds); }
    }
    public record PublicSummary(String title, String normalizedTitle, Difficulty difficulty,
            List<String> skillIds, List<Language> languages) {}

    @Document("problems")
    public record Problem(@org.springframework.data.mongodb.core.mapping.MongoId(org.springframework.data.mongodb.core.mapping.FieldType.STRING) String id, String slug, Lifecycle lifecycle, long draftRevision,
            Draft draft, Long publishedVersion, List<Long> committedVersions, PublicSummary publicSummary,
            Instant createdAt, Instant updatedAt, Instant publishedAt, Instant archivedAt) {
        public Problem { committedVersions=List.copyOf(committedVersions); }
    }

    public record SkillSnapshot(String id, String label, Tier tier) {}
    public record ManifestItem(String testCaseId, Visibility visibility, int order,
            String inputKey, String outputKey, String inputSha256, String outputSha256,
            long inputBytes, long outputBytes, String publicExplanation) {}

    @Document("problem_versions")
    public record ProblemVersion(@org.springframework.data.mongodb.core.mapping.MongoId(org.springframework.data.mongodb.core.mapping.FieldType.STRING) String id, String problemId, long version, Content content,
            List<SkillSnapshot> skills, List<ManifestItem> manifest, Instant preparedAt, String checksum) {
        public ProblemVersion { skills=List.copyOf(skills); manifest=List.copyOf(manifest); }
    }

    @Document("tags")
    public record SkillTag(@org.springframework.data.mongodb.core.mapping.MongoId(org.springframework.data.mongodb.core.mapping.FieldType.STRING) String id, String label, Tier tier, boolean active,
            int taxonomyVersion, Instant createdAt, Instant updatedAt) {}

    @Document("test_case_metadata")
    public record TestCaseMetadata(@org.springframework.data.mongodb.core.mapping.MongoId(org.springframework.data.mongodb.core.mapping.FieldType.STRING) String id, String problemId, Visibility visibility,
            String inputKey, String outputKey, String inputSha256, String outputSha256,
            long inputBytes, long outputBytes, String publicExplanation, Instant createdAt) {}
}
