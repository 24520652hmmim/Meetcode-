--liquibase formatted sql
--changeset meetcode:recommendation-002
CREATE TABLE app.skill_profile_version (
    user_id uuid PRIMARY KEY, version bigint NOT NULL DEFAULT 0 CHECK (version >= 0)
);
CREATE TABLE app.graded_submission_inbox (
    event_id uuid PRIMARY KEY, submission_id uuid NOT NULL UNIQUE, user_id uuid NOT NULL REFERENCES app.skill_profile_version(user_id),
    problem_id uuid NOT NULL, problem_version bigint NOT NULL CHECK (problem_version > 0),
    verdict text NOT NULL CHECK (verdict IN ('ACCEPTED','WRONG_ANSWER','TIME_LIMIT_EXCEEDED','MEMORY_LIMIT_EXCEEDED','COMPILATION_ERROR','RUNTIME_ERROR')),
    difficulty text NOT NULL CHECK (difficulty IN ('EASY','MEDIUM','HARD')), skill_ids text[] NOT NULL,
    submitted_at timestamptz NOT NULL, graded_at timestamptz NOT NULL, payload_hash char(64) NOT NULL
);
CREATE INDEX ix_grade_user_problem ON app.graded_submission_inbox(user_id,problem_id,submitted_at,submission_id);
CREATE TABLE app.user_problem_progress (
    user_id uuid NOT NULL REFERENCES app.skill_profile_version(user_id), problem_id uuid NOT NULL,
    first_attempt_at timestamptz NOT NULL, last_attempt_at timestamptz NOT NULL, first_accepted_at timestamptz,
    attempts bigint NOT NULL CHECK (attempts > 0), accepted_attempts bigint NOT NULL CHECK (accepted_attempts BETWEEN 0 AND attempts),
    PRIMARY KEY (user_id,problem_id)
);
CREATE TABLE app.user_skill_evidence (
    user_id uuid NOT NULL, problem_id uuid NOT NULL, skill_id text NOT NULL,
    first_accepted_at timestamptz, first_solve_difficulty text CHECK (first_solve_difficulty IN ('EASY','MEDIUM','HARD')),
    attempts bigint NOT NULL CHECK (attempts > 0), accepted_attempts bigint NOT NULL CHECK (accepted_attempts BETWEEN 0 AND attempts),
    last_activity_at timestamptz NOT NULL, PRIMARY KEY (user_id,problem_id,skill_id),
    FOREIGN KEY (user_id,problem_id) REFERENCES app.user_problem_progress(user_id,problem_id),
    CHECK ((first_accepted_at IS NULL) = (first_solve_difficulty IS NULL))
);
CREATE INDEX ix_evidence_user_skill ON app.user_skill_evidence(user_id,skill_id);
CREATE TABLE app.recommendation_runs (
    id uuid PRIMARY KEY, user_id uuid NOT NULL REFERENCES app.skill_profile_version(user_id), profile_version bigint NOT NULL,
    algorithm_version integer NOT NULL, goals text[] NOT NULL, difficulty text CHECK (difficulty IN ('EASY','MEDIUM','HARD')),
    status text NOT NULL CHECK (status IN ('PENDING','RUNNING','READY','FAILED','STALE')),
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(), available_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    generated_at timestamptz, expires_at timestamptz, lease_until timestamptz, lease_token uuid,
    attempts integer NOT NULL DEFAULT 0, catalog_version text, source text CHECK (source IN ('RULE_BASED','AI_RERANKED')),
    model text, failure_code text, CHECK ((status='RUNNING') = (lease_until IS NOT NULL AND lease_token IS NOT NULL))
);
CREATE UNIQUE INDEX uq_recommendation_active ON app.recommendation_runs(user_id) WHERE status IN ('PENDING','RUNNING');
CREATE INDEX ix_run_owner ON app.recommendation_runs(user_id,created_at DESC,id DESC);
CREATE INDEX ix_run_work ON app.recommendation_runs(status,available_at,lease_until);
CREATE TABLE app.recommendation_items (
    run_id uuid NOT NULL REFERENCES app.recommendation_runs(id), problem_id uuid NOT NULL,
    position integer NOT NULL CHECK (position BETWEEN 1 AND 10), problem_version bigint NOT NULL CHECK (problem_version > 0),
    skill_id text NOT NULL, reason text NOT NULL, score double precision NOT NULL,
    PRIMARY KEY (run_id,problem_id), UNIQUE (run_id,position)
);
CREATE TABLE app.recommendation_feedback (
    user_id uuid NOT NULL REFERENCES app.skill_profile_version(user_id), event_id uuid NOT NULL,
    run_id uuid NOT NULL, problem_id uuid NOT NULL, action text NOT NULL CHECK (action IN ('CLICKED','DISMISSED','COMPLETED')),
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(), PRIMARY KEY (user_id,event_id),
    FOREIGN KEY (run_id,problem_id) REFERENCES app.recommendation_items(run_id,problem_id)
);
CREATE TABLE app.recommendation_ai_budget (
    day date PRIMARY KEY, calls integer NOT NULL, input_tokens bigint NOT NULL DEFAULT 0, output_tokens bigint NOT NULL DEFAULT 0,
    estimated_cost_micros bigint NOT NULL DEFAULT 0
);
