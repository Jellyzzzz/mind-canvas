package com.mindcanvas.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class ReportRepository {

    private final JdbcTemplate jdbcTemplate;

    public ReportRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Report generation is out of scope for the current milestone, but the table
     * exists and reporting must block later modification of artwork/assessment.
     */
    public boolean existsByCaseId(String caseId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM report WHERE case_id = ?",
                Integer.class,
                caseId);
        return count != null && count > 0;
    }
}
