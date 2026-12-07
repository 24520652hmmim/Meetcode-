package com.meetcode.evaluation.integration;

import com.meetcode.evaluation.domain.Deadline;
import com.meetcode.evaluation.domain.Evaluation.*;

import java.util.Optional;

public interface JudgeData {
    Optional<ExecutionData> execution(Job job, Deadline deadline) throws InterruptedException;
    Manifest manifest(Job job, Deadline deadline) throws InterruptedException;
    byte[] artifact(Job job, Case test, boolean input, Deadline deadline) throws InterruptedException;
}
