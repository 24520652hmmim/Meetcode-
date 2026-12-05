--liquibase formatted sql
--changeset meetcode:submission-002-durable-pipeline
CREATE TABLE app.submissions (
 id UUID PRIMARY KEY, user_id UUID NOT NULL, problem_id VARCHAR(256) NOT NULL,
 problem_version BIGINT NOT NULL CHECK(problem_version>0),
 difficulty VARCHAR(16) NOT NULL CHECK(difficulty IN ('EASY','MEDIUM','HARD')),
 skill_ids JSONB NOT NULL CHECK(jsonb_typeof(skill_ids)='array' AND jsonb_array_length(skill_ids) BETWEEN 1 AND 10),
 language VARCHAR(16) NOT NULL CHECK(language IN ('PYTHON','CPP','JAVA')),
 source_code TEXT NOT NULL CHECK(octet_length(source_code) BETWEEN 1 AND 65536), source_sha256 CHAR(64) NOT NULL CHECK(source_sha256 ~ '^[a-f0-9]{64}$'),
 battle_id UUID, status VARCHAR(32) NOT NULL CHECK(status IN ('PENDING','QUEUED','RUNNING','ACCEPTED','WRONG_ANSWER','TIME_LIMIT_EXCEEDED','MEMORY_LIMIT_EXCEEDED','COMPILATION_ERROR','RUNTIME_ERROR','SYSTEM_ERROR')),
 attempt_id UUID NOT NULL UNIQUE, time_limit_ms INTEGER NOT NULL CHECK(time_limit_ms BETWEEN 100 AND 10000),
 memory_limit_mb INTEGER NOT NULL CHECK(memory_limit_mb BETWEEN 32 AND 1024),
 submitted_at TIMESTAMPTZ NOT NULL, queued_at TIMESTAMPTZ, started_at TIMESTAMPTZ, graded_at TIMESTAMPTZ, updated_at TIMESTAMPTZ NOT NULL,
 row_version BIGINT NOT NULL DEFAULT 0,
 CHECK(status<>'QUEUED' OR queued_at IS NOT NULL),CHECK(status<>'RUNNING' OR started_at IS NOT NULL),
 CHECK((status IN ('PENDING','QUEUED','RUNNING') AND graded_at IS NULL) OR (status NOT IN ('PENDING','QUEUED','RUNNING') AND graded_at IS NOT NULL))
);
CREATE INDEX ix_submissions_owner_time ON app.submissions(user_id,submitted_at DESC,id DESC);
CREATE INDEX ix_submissions_owner_problem_time ON app.submissions(user_id,problem_id,submitted_at DESC,id DESC);
CREATE TABLE app.submission_results (
 submission_id UUID PRIMARY KEY REFERENCES app.submissions(id),attempt_id UUID NOT NULL,
 verdict VARCHAR(32) NOT NULL CHECK(verdict IN ('ACCEPTED','WRONG_ANSWER','TIME_LIMIT_EXCEEDED','MEMORY_LIMIT_EXCEEDED','COMPILATION_ERROR','RUNTIME_ERROR','SYSTEM_ERROR')),
 passed_test_cases INTEGER CHECK(passed_test_cases>=0),total_test_cases INTEGER CHECK(total_test_cases BETWEEN 0 AND 100),
 execution_time_ms BIGINT CHECK(execution_time_ms>=0),memory_used_kb BIGINT CHECK(memory_used_kb>=0),
 failure_code VARCHAR(40) CHECK(failure_code IN ('WORKER_UNAVAILABLE','INTERNAL_FAILURE','ARTIFACT_UNAVAILABLE','EXECUTION_INFRASTRUCTURE_ERROR')),
 result_fingerprint CHAR(64) NOT NULL,created_at TIMESTAMPTZ NOT NULL,
 CHECK((passed_test_cases IS NULL)=(total_test_cases IS NULL)),CHECK(passed_test_cases<=total_test_cases),
 CHECK(verdict<>'ACCEPTED' OR (total_test_cases IS NOT NULL AND passed_test_cases IS NOT NULL AND total_test_cases>0 AND passed_test_cases=total_test_cases)),
 CHECK(verdict<>'WRONG_ANSWER' OR (total_test_cases IS NOT NULL AND passed_test_cases IS NOT NULL AND total_test_cases>0 AND passed_test_cases<total_test_cases)),
 CHECK((verdict='SYSTEM_ERROR')=(failure_code IS NOT NULL))
);
CREATE TABLE app.test_case_results (
 submission_id UUID NOT NULL REFERENCES app.submission_results(submission_id),case_index INTEGER NOT NULL CHECK(case_index BETWEEN 0 AND 99),
 visibility VARCHAR(8) NOT NULL CHECK(visibility IN ('PUBLIC','HIDDEN')),
 verdict VARCHAR(32) NOT NULL CHECK(verdict IN ('ACCEPTED','WRONG_ANSWER','TIME_LIMIT_EXCEEDED','MEMORY_LIMIT_EXCEEDED','COMPILATION_ERROR','RUNTIME_ERROR','SYSTEM_ERROR')),
 execution_time_ms BIGINT CHECK(execution_time_ms>=0),memory_used_kb BIGINT CHECK(memory_used_kb>=0),PRIMARY KEY(submission_id,case_index)
);
CREATE TABLE app.outbox_events (
 event_id UUID PRIMARY KEY,aggregate_id UUID NOT NULL REFERENCES app.submissions(id),event_type VARCHAR(64) NOT NULL CHECK(event_type IN ('submission.requested.v1','submission.graded.v1')),
 schema_version INTEGER NOT NULL CHECK(schema_version=1),routing_key VARCHAR(64) NOT NULL,payload JSONB NOT NULL CHECK(jsonb_typeof(payload)='object'),correlation_id UUID NOT NULL,
 status VARCHAR(16) NOT NULL DEFAULT 'NEW' CHECK(status IN ('NEW','IN_FLIGHT','PUBLISHED','FAILED')),
 attempt_count INTEGER NOT NULL DEFAULT 0 CHECK(attempt_count>=0),next_attempt_at TIMESTAMPTZ NOT NULL,
 lease_owner VARCHAR(64),lease_until TIMESTAMPTZ,lease_token UUID,created_at TIMESTAMPTZ NOT NULL,published_at TIMESTAMPTZ,last_error VARCHAR(40),
 UNIQUE(aggregate_id,event_type),CHECK((status='IN_FLIGHT')=(lease_token IS NOT NULL AND lease_until IS NOT NULL AND lease_owner IS NOT NULL)),
 CHECK(status<>'PUBLISHED' OR published_at IS NOT NULL)
);
CREATE INDEX ix_outbox_due ON app.outbox_events(status,next_attempt_at,created_at);
CREATE INDEX ix_outbox_lease ON app.outbox_events(lease_until) WHERE status='IN_FLIGHT';
CREATE TABLE app.processed_messages (
 consumer_name VARCHAR(64) NOT NULL,event_id UUID NOT NULL,payload_hash CHAR(64) NOT NULL,submission_id UUID NOT NULL,
 processed_at TIMESTAMPTZ NOT NULL,outcome VARCHAR(32) NOT NULL,conflict_count INTEGER NOT NULL DEFAULT 0,last_conflict_at TIMESTAMPTZ,
 PRIMARY KEY(consumer_name,event_id)
);
CREATE TABLE app.submission_idempotency (
 user_id UUID NOT NULL,idempotency_key VARCHAR(128) NOT NULL,request_fingerprint CHAR(64) NOT NULL,
 submission_id UUID NOT NULL REFERENCES app.submissions(id),created_at TIMESTAMPTZ NOT NULL,PRIMARY KEY(user_id,idempotency_key)
);
CREATE INDEX ix_submission_keys_created ON app.submission_idempotency(created_at);
CREATE TABLE app.submission_rate_limits (
 user_id UUID NOT NULL,window_start TIMESTAMPTZ NOT NULL,accepted_count INTEGER NOT NULL CHECK(accepted_count>0),PRIMARY KEY(user_id,window_start)
);
CREATE INDEX ix_submission_rate_window ON app.submission_rate_limits(window_start);
