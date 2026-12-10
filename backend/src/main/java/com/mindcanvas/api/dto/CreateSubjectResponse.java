package com.mindcanvas.api.dto;

import java.time.LocalDateTime;

public record CreateSubjectResponse(String id, LocalDateTime createdAt) {
}
