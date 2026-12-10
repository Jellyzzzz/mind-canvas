package com.mindcanvas.api.dto;

import com.mindcanvas.service.AnalysisMetrics;
import java.time.LocalDateTime;

public record CaseResponse(
        String caseId,
        String subjectId,
        LocalDateTime createdAt,
        LocalDateTime completedAt,
        ArtworkView artwork,
        AnalysisMetrics artworkAnalysis,
        AssessmentView assessment,
        boolean readyForReport) {
}
