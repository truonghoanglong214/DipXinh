package com.dipxinh.support.internal.domain;

public record AiTriageResult(
    String suggestedPriority,
    String suggestedCategory,
    String summary,
    String suspectedRootCause,
    String draftReply,
    double confidence,
    String model
) {}
