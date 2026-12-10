package com.mindcanvas.api;

import com.mindcanvas.api.dto.ArtworkView;
import com.mindcanvas.api.dto.AssessmentView;
import com.mindcanvas.api.dto.CaseResponse;
import com.mindcanvas.domain.Artwork;
import com.mindcanvas.service.CaseQueryService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class CaseController {

    private final CaseQueryService caseQueryService;

    public CaseController(CaseQueryService caseQueryService) {
        this.caseQueryService = caseQueryService;
    }

    @GetMapping("/cases/{caseId}")
    public CaseResponse getCase(@PathVariable String caseId) {
        CaseQueryService.CaseAggregate aggregate = caseQueryService.getCase(caseId);
        Artwork artwork = aggregate.artwork();
        return new CaseResponse(
                aggregate.analysisCase().id(),
                aggregate.analysisCase().subjectId(),
                aggregate.analysisCase().createdAt(),
                aggregate.analysisCase().completedAt(),
                artwork == null ? null : new ArtworkView(
                        artwork.id(),
                        artwork.originalFilename(),
                        artwork.contentType(),
                        artwork.fileSize()),
                AnalysisViewMapper.toMetrics(aggregate.artworkAnalysis()),
                aggregate.assessment() == null ? null : new AssessmentView(
                        aggregate.assessment().depressionScore(),
                        aggregate.assessment().anxietyScore(),
                        aggregate.assessment().stressScore()),
                aggregate.readyForReport());
    }
}
