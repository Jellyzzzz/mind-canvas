package com.mindcanvas.domain;

import java.time.LocalDateTime;

public record ArtworkAnalysis(
        String artworkId,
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
        int connectedComponentCount,
        LocalDateTime createdAt) {
}
