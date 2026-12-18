package com.meetcode.evaluation.judge;

import com.meetcode.evaluation.domain.Evaluation.Language;

import java.util.Collection;
import java.util.EnumMap;
import java.util.Map;

public final class ExecutorFactory {
    private final Map<Language, CodeExecutor> executors;

    public ExecutorFactory(Collection<CodeExecutor> strategies) {
        var registered = new EnumMap<Language, CodeExecutor>(Language.class);
        for (CodeExecutor executor : strategies) {
            if (registered.putIfAbsent(executor.language(), executor) != null) {
                throw new IllegalArgumentException("Duplicate evaluation executor");
            }
        }
        if (registered.size() != Language.values().length) {
            throw new IllegalArgumentException("Missing evaluation executor");
        }
        executors = Map.copyOf(registered);
    }

    public CodeExecutor get(Language language) {
        CodeExecutor executor = executors.get(language);
        if (executor == null) throw new IllegalArgumentException("Unsupported evaluation language");
        return executor;
    }
}
