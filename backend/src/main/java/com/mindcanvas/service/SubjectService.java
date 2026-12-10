package com.mindcanvas.service;

import com.mindcanvas.domain.AnalysisCase;
import com.mindcanvas.domain.Subject;
import com.mindcanvas.exception.ResourceNotFoundException;
import com.mindcanvas.repository.CaseRepository;
import com.mindcanvas.repository.SubjectRepository;
import com.mindcanvas.util.Ids;
import com.mindcanvas.util.Timestamps;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class SubjectService {

    private final SubjectRepository subjectRepository;
    private final CaseRepository caseRepository;

    public SubjectService(SubjectRepository subjectRepository, CaseRepository caseRepository) {
        this.subjectRepository = subjectRepository;
        this.caseRepository = caseRepository;
    }

    public Subject createSubject() {
        Subject subject = new Subject(UUID.randomUUID().toString(), Timestamps.now());
        subjectRepository.insert(subject);
        return subject;
    }

    public AnalysisCase createCase(String rawSubjectId) {
        String subjectId = Ids.requireUuid(rawSubjectId, "subjectId");
        if (!subjectRepository.existsById(subjectId)) {
            throw new ResourceNotFoundException("Subject 不存在: " + subjectId);
        }
        AnalysisCase analysisCase = new AnalysisCase(
                UUID.randomUUID().toString(),
                subjectId,
                Timestamps.now(),
                null);
        caseRepository.insert(analysisCase);
        return analysisCase;
    }
}
