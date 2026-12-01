package com.cinematch.service;

import com.cinematch.recommender.eval.EvaluationReport;
import com.cinematch.recommender.eval.OfflineEvaluator;
import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

/** Runs the offline evaluation for the Model Lab page and remembers the latest report. */
@Service
public class LabService {

    private final OfflineEvaluator evaluator;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private volatile EvaluationReport lastReport;

    public LabService(OfflineEvaluator evaluator) {
        this.evaluator = evaluator;
    }

    /** Runs synchronously (a few seconds). Only one evaluation at a time. */
    public EvaluationReport runEvaluation() {
        if (!running.compareAndSet(false, true)) {
            throw new IllegalStateException("An evaluation is already running.");
        }
        try {
            lastReport = evaluator.evaluate();
            return lastReport;
        } finally {
            running.set(false);
        }
    }

    public Optional<EvaluationReport> lastReport() {
        return Optional.ofNullable(lastReport);
    }
}
