package com.mindcanvas.service;

public record ValidatedImage(
        byte[] bytes,
        String originalFilename,
        String contentType,
        String extension,
        int width,
        int height) {
}
