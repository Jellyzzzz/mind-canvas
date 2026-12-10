package com.mindcanvas.api.dto;

import com.mindcanvas.service.AnalysisMetrics;

public record UploadArtworkResponse(
        String caseId,
        String artworkId,
        String originalFilename,
        String contentType,
        long fileSize,
        boolean analysisReady,
        AnalysisMetrics analysis,
        String analysisError) {
}
