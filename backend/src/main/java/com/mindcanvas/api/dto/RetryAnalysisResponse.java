package com.mindcanvas.api.dto;

import com.mindcanvas.service.AnalysisMetrics;

public record RetryAnalysisResponse(
        String artworkId,
        boolean analysisReady,
        AnalysisMetrics analysis) {
}
