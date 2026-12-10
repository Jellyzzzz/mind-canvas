package com.mindcanvas.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.mindcanvas.api.dto.AssessmentResponse;
import com.mindcanvas.domain.Assessment;
import com.mindcanvas.service.AssessmentService;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AssessmentController {

    private final AssessmentService assessmentService;

    public AssessmentController(AssessmentService assessmentService) {
        this.assessmentService = assessmentService;
    }

    @PutMapping("/cases/{caseId}/assessment")
    public AssessmentResponse submitAssessment(
            @PathVariable String caseId,
            @RequestBody JsonNode body) {
        Assessment assessment = assessmentService.submit(caseId, body);
        return new AssessmentResponse(
                assessment.caseId(),
                assessment.depressionScore(),
                assessment.anxietyScore(),
                assessment.stressScore());
    }
}
