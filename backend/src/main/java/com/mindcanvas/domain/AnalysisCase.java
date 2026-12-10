package com.mindcanvas.domain;

import java.time.LocalDateTime;

public record AnalysisCase(
        String id,
        String subjectId,
        LocalDateTime createdAt,
        LocalDateTime completedAt) {
}
