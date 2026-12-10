package com.mindcanvas.api;

import com.mindcanvas.domain.ArtworkAnalysis;
import com.mindcanvas.service.AnalysisMetrics;

final class AnalysisViewMapper {

    private AnalysisViewMapper() {
    }

    static AnalysisMetrics toMetrics(ArtworkAnalysis analysis) {
        if (analysis == null) {
            return null;
        }
        return new AnalysisMetrics(
                analysis.width(),
                analysis.height(),
                analysis.foregroundRatio(),
                analysis.bboxWidthRatio(),
                analysis.bboxHeightRatio(),
                analysis.centerX(),
                analysis.centerY(),
                analysis.leftRatio(),
                analysis.centerRatio(),
                analysis.rightRatio(),
                analysis.upperRatio(),
                analysis.middleRatio(),
                analysis.lowerRatio(),
                analysis.edgeDensity(),
                analysis.connectedComponentCount());
    }
}
