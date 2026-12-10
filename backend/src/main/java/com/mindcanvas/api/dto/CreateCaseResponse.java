package com.mindcanvas.api.dto;

import java.time.LocalDateTime;

public record CreateCaseResponse(String id, String subjectId, LocalDateTime createdAt) {
}
