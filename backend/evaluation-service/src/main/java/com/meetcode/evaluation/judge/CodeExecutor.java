package com.meetcode.evaluation.judge;

import com.meetcode.evaluation.domain.Deadline;
import com.meetcode.evaluation.domain.Evaluation.*;
import com.meetcode.evaluation.sandbox.SandboxRuntime.Observation;

import java.util.Map;

public interface CodeExecutor {
    Language language();
    Compilation prepare(Job job, byte[] source, Deadline deadline) throws InterruptedException;
    Observation executeCase(Job job, Limits limits, Compilation compilation, byte[] stdin, Deadline deadline)
            throws InterruptedException;

    // This attempt owns the bounded in-memory files. DockerSandbox owns and removes containers.
    record Compilation(Map<String, byte[]> files, Verdict failure) {
        public Compilation { files = Map.copyOf(files); }
        @Override public String toString() { return "Compilation[redacted]"; }
    }
}
