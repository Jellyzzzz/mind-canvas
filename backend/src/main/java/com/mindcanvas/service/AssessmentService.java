package com.mindcanvas.service;

import com.mindcanvas.domain.Assessment;
import com.mindcanvas.exception.ConflictException;
import com.mindcanvas.exception.InvalidRequestException;
import com.mindcanvas.exception.ResourceNotFoundException;
import com.mindcanvas.repository.AssessmentRepository;
import com.mindcanvas.repository.CaseRepository;
import com.mindcanvas.repository.ReportRepository;
import com.mindcanvas.util.Ids;
import com.mindcanvas.util.Timestamps;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

@Service
public class AssessmentService {

    private final CaseRepository caseRepository;
    private final AssessmentRepository assessmentRepository;
    private final ReportRepository reportRepository;
    private final Dass21Scorer dass21Scorer;
    private final ObjectMapper objectMapper;

    public AssessmentService(
            CaseRepository caseRepository,
            AssessmentRepository assessmentRepository,
            ReportRepository reportRepository,
            Dass21Scorer dass21Scorer,
            ObjectMapper objectMapper) {
        this.caseRepository = caseRepository;
        this.assessmentRepository = assessmentRepository;
        this.reportRepository = reportRepository;
        this.dass21Scorer = dass21Scorer;
        this.objectMapper = objectMapper;
    }

    public Assessment submit(String rawCaseId, JsonNode body) {
        String caseId = Ids.requireUuid(rawCaseId, "caseId");
        caseRepository.findById(caseId)
                .orElseThrow(() -> new ResourceNotFoundException("Case 不存在: " + caseId));
        if (reportRepository.existsByCaseId(caseId)) {
            throw new ConflictException("报告已生成，禁止修改量表答卷");
        }

        int[] answers = parseAnswers(body);
        Dass21Scorer.Dass21Scores scores = dass21Scorer.score(answers);

        String answersJson;
        try {
            answersJson = objectMapper.writeValueAsString(answers);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("无法序列化量表答案", e);
        }

        Assessment assessment = new Assessment(
                caseId,
                answersJson,
                scores.depressionScore(),
                scores.anxietyScore(),
                scores.stressScore(),
                Timestamps.now());
        assessmentRepository.upsert(assessment);
        return assessment;
    }

    /** Strict parsing: no coercion from strings, decimals or out-of-range values. */
    private int[] parseAnswers(JsonNode body) {
        if (body == null || !body.isObject()) {
            throw new InvalidRequestException("请求体必须是包含 answers 数组的 JSON 对象");
        }
        JsonNode answersNode = body.get("answers");
        if (answersNode == null || !answersNode.isArray()) {
            throw new InvalidRequestException("answers 必须是数组");
        }
        if (answersNode.size() != Dass21Scorer.QUESTION_COUNT) {
            throw new InvalidRequestException("必须提交恰好 21 个答案");
        }

        int[] answers = new int[Dass21Scorer.QUESTION_COUNT];
        for (int i = 0; i < answersNode.size(); i++) {
            JsonNode node = answersNode.get(i);
            if (!node.isIntegralNumber() || !node.canConvertToInt()) {
                throw new InvalidRequestException("第 " + (i + 1) + " 个答案必须是 0-3 的整数");
            }
            int value = node.intValue();
            if (value < 0 || value > 3) {
                throw new InvalidRequestException("第 " + (i + 1) + " 个答案必须是 0-3 的整数");
            }
            answers[i] = value;
        }
        return answers;
    }
}
