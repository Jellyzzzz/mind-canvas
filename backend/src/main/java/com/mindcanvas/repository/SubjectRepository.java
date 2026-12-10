package com.mindcanvas.repository;

import com.mindcanvas.domain.Subject;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class SubjectRepository {

    private static final RowMapper<Subject> MAPPER = (rs, rowNum) -> new Subject(
            rs.getString("id"),
            rs.getObject("created_at", java.time.LocalDateTime.class));

    private final JdbcTemplate jdbcTemplate;

    public SubjectRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void insert(Subject subject) {
        jdbcTemplate.update(
                "INSERT INTO subject (id, created_at) VALUES (?, ?)",
                subject.id(),
                subject.createdAt());
    }

    public Optional<Subject> findById(String id) {
        List<Subject> rows = jdbcTemplate.query(
                "SELECT id, created_at FROM subject WHERE id = ?",
                MAPPER,
                id);
        return rows.stream().findFirst();
    }

    public boolean existsById(String id) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM subject WHERE id = ?",
                Integer.class,
                id);
        return count != null && count > 0;
    }
}
