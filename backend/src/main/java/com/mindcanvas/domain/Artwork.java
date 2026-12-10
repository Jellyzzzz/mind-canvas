package com.mindcanvas.domain;

import java.time.LocalDateTime;

public record Artwork(
        String id,
        String caseId,
        String storageKey,
        String originalFilename,
        String contentType,
        long fileSize,
        LocalDateTime createdAt) {
}
