package com.mindcanvas.repository;

import com.mindcanvas.domain.Artwork;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class ArtworkRepository {

    private static final RowMapper<Artwork> MAPPER = (rs, rowNum) -> new Artwork(
            rs.getString("id"),
            rs.getString("case_id"),
            rs.getString("storage_key"),
            rs.getString("original_filename"),
            rs.getString("content_type"),
            rs.getLong("file_size"),
            rs.getObject("created_at", LocalDateTime.class));

    private final JdbcTemplate jdbcTemplate;

    public ArtworkRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void insert(Artwork artwork) {
        jdbcTemplate.update(
                """
                INSERT INTO artwork
                    (id, case_id, storage_key, original_filename, content_type, file_size, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """,
                artwork.id(),
                artwork.caseId(),
                artwork.storageKey(),
                artwork.originalFilename(),
                artwork.contentType(),
                artwork.fileSize(),
                artwork.createdAt());
    }

    public void updateContentMetadata(
            String id,
            String storageKey,
            String originalFilename,
            String contentType,
            long fileSize) {
        jdbcTemplate.update(
                """
                UPDATE artwork
                   SET storage_key = ?, original_filename = ?, content_type = ?, file_size = ?
                 WHERE id = ?
                """,
                storageKey,
                originalFilename,
                contentType,
                fileSize,
                id);
    }

    public Optional<Artwork> findById(String id) {
        List<Artwork> rows = jdbcTemplate.query(
                """
                SELECT id, case_id, storage_key, original_filename, content_type, file_size, created_at
                  FROM artwork
                 WHERE id = ?
                """,
                MAPPER,
                id);
        return rows.stream().findFirst();
    }

    public Optional<Artwork> findByCaseId(String caseId) {
        List<Artwork> rows = jdbcTemplate.query(
                """
                SELECT id, case_id, storage_key, original_filename, content_type, file_size, created_at
                  FROM artwork
                 WHERE case_id = ?
                """,
                MAPPER,
                caseId);
        return rows.stream().findFirst();
    }
}
