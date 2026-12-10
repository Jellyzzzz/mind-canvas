package com.mindcanvas.service;

import com.mindcanvas.domain.AnalysisCase;
import com.mindcanvas.domain.Artwork;
import com.mindcanvas.domain.ArtworkAnalysis;
import com.mindcanvas.domain.Assessment;
import com.mindcanvas.exception.ResourceNotFoundException;
import com.mindcanvas.repository.ArtworkAnalysisRepository;
import com.mindcanvas.repository.ArtworkRepository;
import com.mindcanvas.repository.AssessmentRepository;
import com.mindcanvas.repository.CaseRepository;
import com.mindcanvas.util.Ids;
import java.util.Optional;
import org.springframework.stereotype.Service;

@Service
public class CaseQueryService {

    private final CaseRepository caseRepository;
    private final ArtworkRepository artworkRepository;
    private final ArtworkAnalysisRepository artworkAnalysisRepository;
    private final AssessmentRepository assessmentRepository;

    public CaseQueryService(
            CaseRepository caseRepository,
            ArtworkRepository artworkRepository,
            ArtworkAnalysisRepository artworkAnalysisRepository,
            AssessmentRepository assessmentRepository) {
        this.caseRepository = caseRepository;
        this.artworkRepository = artworkRepository;
        this.artworkAnalysisRepository = artworkAnalysisRepository;
        this.assessmentRepository = assessmentRepository;
    }

    public CaseAggregate getCase(String rawCaseId) {
        String caseId = Ids.requireUuid(rawCaseId, "caseId");
        AnalysisCase analysisCase = caseRepository.findById(caseId)
                .orElseThrow(() -> new ResourceNotFoundException("Case 不存在: " + caseId));

        Optional<Artwork> artwork = artworkRepository.findByCaseId(caseId);
        Optional<ArtworkAnalysis> analysis = artwork
                .flatMap(a -> artworkAnalysisRepository.findByArtworkId(a.id()));
        Optional<Assessment> assessment = assessmentRepository.findByCaseId(caseId);

        boolean readyForReport = analysis.isPresent() && assessment.isPresent();
        return new CaseAggregate(analysisCase, artwork.orElse(null), analysis.orElse(null),
                assessment.orElse(null), readyForReport);
    }

    public record CaseAggregate(
            AnalysisCase analysisCase,
            Artwork artwork,
            ArtworkAnalysis artworkAnalysis,
            Assessment assessment,
            boolean readyForReport) {
    }
}
