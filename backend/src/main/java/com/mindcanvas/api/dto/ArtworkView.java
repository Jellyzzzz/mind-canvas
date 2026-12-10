package com.mindcanvas.api.dto;

public record ArtworkView(
        String id,
        String originalFilename,
        String contentType,
        long fileSize) {
}
