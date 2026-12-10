package com.mindcanvas.repository;

import com.mindcanvas.domain.Assessment;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class AssessmentRepository {

    private static final RowMapper<Assessment> MAPPER = (rs, rowNum) -> new Assessment(
            rs.getString("case_id"),
            rs.getString("answers"),
            rs.getInt("depression_score"),
            rs.getInt("anxiety_score"),
            rs.getInt("stress_score"),
            rs.getObject("created_at", LocalDateTime.class));

    private final JdbcTemplate jdbcTemplate;

    public AssessmentRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void upsert(Assessment assessment) {
        jdbcTemplate.update(
                """
                INSERT INTO assessment
                    (case_id, answers, depression_score, anxiety_score, stress_score, created_at)
                VALUES (?, CAST(? AS JSON), ?, ?, ?, ?) AS new
                ON DUPLICATE KEY UPDATE
                    answers = new.answers,
                    depression_score = new.depression_score,
                    anxiety_score = new.anxiety_score,
                    stress_score = new.stress_score,
                    created_at = new.created_at
                """,
                assessment.caseId(),
                assessment.answersJson(),
                assessment.depressionScore(),
                assessment.anxietyScore(),
                assessment.stressScore(),
                assessment.createdAt());
    }

    public Optional<Assessment> findByCaseId(String caseId) {
        List<Assessment> rows = jdbcTemplate.query(
                """
                SELECT case_id, answers, depression_score, anxiety_score, stress_score, created_at
                  FROM assessment
                 WHERE case_id = ?
                """,
                MAPPER,
                caseId);
        return rows.stream().findFirst();
    }
}
