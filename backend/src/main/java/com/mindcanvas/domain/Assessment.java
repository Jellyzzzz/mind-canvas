package com.mindcanvas.domain;

import java.time.LocalDateTime;

public record Assessment(
        String caseId,
        String answersJson,
        int depressionScore,
        int anxietyScore,
        int stressScore,
        LocalDateTime createdAt) {
}
