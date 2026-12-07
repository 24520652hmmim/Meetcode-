package com.meetcode.evaluation.sandbox;

import com.meetcode.evaluation.domain.Deadline;
import com.meetcode.evaluation.domain.Evaluation.Job;

import java.util.Map;

public interface SandboxRuntime {
    enum Stage { PROBE, COMPILE, RUN }
    enum Outcome { EXITED, DEADLINE, OUTPUT_LIMIT, OOM }

    record Invocation(Job job, String image, Stage stage, int timeMs, int memoryMb,
                      int stdoutLimit, Map<String, byte[]> files) {
        public Invocation { files = Map.copyOf(files); }
        @Override public String toString() { return "SandboxInvocation[" + stage + "]"; }
    }

    record Observation(Outcome outcome, long exitCode, byte[] stdout, Long runtimeMs, Long memoryKb) {}

    Observation run(Invocation invocation, Deadline deadline) throws InterruptedException;
}
