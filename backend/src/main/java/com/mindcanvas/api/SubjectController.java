package com.mindcanvas.api;

import com.mindcanvas.api.dto.CreateCaseResponse;
import com.mindcanvas.api.dto.CreateSubjectResponse;
import com.mindcanvas.domain.AnalysisCase;
import com.mindcanvas.domain.Subject;
import com.mindcanvas.service.SubjectService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SubjectController {

    private final SubjectService subjectService;

    public SubjectController(SubjectService subjectService) {
        this.subjectService = subjectService;
    }

    @PostMapping("/subjects")
    @ResponseStatus(HttpStatus.CREATED)
    public CreateSubjectResponse createSubject() {
        Subject subject = subjectService.createSubject();
        return new CreateSubjectResponse(subject.id(), subject.createdAt());
    }

    @PostMapping("/subjects/{subjectId}/cases")
    @ResponseStatus(HttpStatus.CREATED)
    public CreateCaseResponse createCase(@PathVariable String subjectId) {
        AnalysisCase analysisCase = subjectService.createCase(subjectId);
        return new CreateCaseResponse(
                analysisCase.id(), analysisCase.subjectId(), analysisCase.createdAt());
    }
}
