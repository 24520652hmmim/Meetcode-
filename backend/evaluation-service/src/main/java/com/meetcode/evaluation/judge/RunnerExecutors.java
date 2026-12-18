package com.meetcode.evaluation.judge;

import com.meetcode.evaluation.domain.Deadline;
import com.meetcode.evaluation.domain.Evaluation.*;
import com.meetcode.evaluation.sandbox.RunnerArchive;
import com.meetcode.evaluation.sandbox.SandboxRuntime;
import com.meetcode.evaluation.sandbox.SandboxRuntime.*;

import java.util.HashMap;
import java.util.Map;

public final class RunnerExecutors {
    public static final int COMPILE_MEMORY_MB = 512;
    public static final int STDOUT_LIMIT = 1 << 20;

    private RunnerExecutors() {}

    public static final class Python extends Runner {
        public Python(SandboxRuntime sandbox, String image) { super(sandbox, image, Language.PYTHON); }

        @Override public Compilation prepare(Job job, byte[] source, Deadline deadline) {
            return new Compilation(Map.of("main.py", source), null);
        }
    }

    public static final class Cpp extends Compiler {
        public Cpp(SandboxRuntime sandbox, String image, int timeoutMs) {
            super(sandbox, image, Language.CPP, timeoutMs, "main.cpp");
        }
    }

    public static final class Java extends Compiler {
        public Java(SandboxRuntime sandbox, String image, int timeoutMs) {
            super(sandbox, image, Language.JAVA, timeoutMs, "Main.java");
        }
    }

    private abstract static class Runner implements CodeExecutor {
        final SandboxRuntime sandbox;
        final String image;
        private final Language language;

        Runner(SandboxRuntime sandbox, String image, Language language) {
            this.sandbox = sandbox;
            this.image = image;
            this.language = language;
        }

        @Override public final Language language() { return language; }

        @Override
        public Observation executeCase(Job job, Limits limits, Compilation compilation, byte[] stdin, Deadline deadline)
                throws InterruptedException {
            if (language == Language.JAVA && limits.memoryMb() < 64) {
                throw new Failure(FailureCode.EXECUTION_INFRASTRUCTURE_ERROR);
            }
            var files = new HashMap<>(compilation.files());
            files.put("input", stdin);
            return sandbox.run(new Invocation(job, image, Stage.RUN, limits.timeMs(), limits.memoryMb(),
                    STDOUT_LIMIT, files), deadline);
        }
    }

    private abstract static class Compiler extends Runner {
        private final int timeoutMs;
        private final String filename;

        Compiler(SandboxRuntime sandbox, String image, Language language, int timeoutMs, String filename) {
            super(sandbox, image, language);
            this.timeoutMs = timeoutMs;
            this.filename = filename;
        }

        @Override public Compilation prepare(Job job, byte[] source, Deadline deadline) throws InterruptedException {
            var result = sandbox.run(new Invocation(job, image, Stage.COMPILE, timeoutMs, COMPILE_MEMORY_MB,
                    RunnerArchive.COMPILE_STDOUT_LIMIT, Map.of(filename, source)), deadline);
            if (result.outcome() == Outcome.DEADLINE || result.outcome() == Outcome.OOM
                    || result.outcome() == Outcome.OUTPUT_LIMIT || result.exitCode() == 42) {
                return new Compilation(Map.of(), Verdict.COMPILATION_ERROR);
            }
            if (result.exitCode() != 0) throw new Failure(FailureCode.EXECUTION_INFRASTRUCTURE_ERROR);
            return new Compilation(RunnerArchive.unpack(language(), result.stdout()), null);
        }
    }
}
