package com.mindcanvas.service;

/** Raw metrics returned by the FastAPI image service (camelCase JSON). */
public record AnalysisMetrics(
        int width,
        int height,
        double foregroundRatio,
        double bboxWidthRatio,
        double bboxHeightRatio,
        double centerX,
        double centerY,
        double leftRatio,
        double centerRatio,
        double rightRatio,
        double upperRatio,
        double middleRatio,
        double lowerRatio,
        double edgeDensity,
        int connectedComponentCount) {
}
