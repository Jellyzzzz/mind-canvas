package com.mindcanvas.repository;

import com.mindcanvas.domain.AnalysisCase;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class CaseRepository {

    private static final RowMapper<AnalysisCase> MAPPER = (rs, rowNum) -> new AnalysisCase(
            rs.getString("id"),
            rs.getString("subject_id"),
            rs.getObject("created_at", LocalDateTime.class),
            rs.getObject("completed_at", LocalDateTime.class));

    private final JdbcTemplate jdbcTemplate;

    public CaseRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void insert(AnalysisCase analysisCase) {
        jdbcTemplate.update(
                "INSERT INTO analysis_case (id, subject_id, created_at, completed_at) VALUES (?, ?, ?, ?)",
                analysisCase.id(),
                analysisCase.subjectId(),
                analysisCase.createdAt(),
                analysisCase.completedAt());
    }

    public Optional<AnalysisCase> findById(String id) {
        List<AnalysisCase> rows = jdbcTemplate.query(
                "SELECT id, subject_id, created_at, completed_at FROM analysis_case WHERE id = ?",
                MAPPER,
                id);
        return rows.stream().findFirst();
    }
}
