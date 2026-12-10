package com.mindcanvas.api.dto;

public record AssessmentResponse(
        String caseId,
        int depressionScore,
        int anxietyScore,
        int stressScore) {
}
