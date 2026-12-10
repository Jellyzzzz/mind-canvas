package com.mindcanvas.repository;

import com.mindcanvas.domain.ArtworkAnalysis;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class ArtworkAnalysisRepository {

    private static final RowMapper<ArtworkAnalysis> MAPPER = (rs, rowNum) -> new ArtworkAnalysis(
            rs.getString("artwork_id"),
            rs.getInt("width"),
            rs.getInt("height"),
            rs.getDouble("foreground_ratio"),
            rs.getDouble("bbox_width_ratio"),
            rs.getDouble("bbox_height_ratio"),
            rs.getDouble("center_x"),
            rs.getDouble("center_y"),
            rs.getDouble("left_ratio"),
            rs.getDouble("center_ratio"),
            rs.getDouble("right_ratio"),
            rs.getDouble("upper_ratio"),
            rs.getDouble("middle_ratio"),
            rs.getDouble("lower_ratio"),
            rs.getDouble("edge_density"),
            rs.getInt("connected_component_count"),
            rs.getObject("created_at", LocalDateTime.class));

    private final JdbcTemplate jdbcTemplate;

    public ArtworkAnalysisRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void insert(ArtworkAnalysis analysis) {
        jdbcTemplate.update(
                """
                INSERT INTO artwork_analysis
                    (artwork_id, width, height, foreground_ratio, bbox_width_ratio, bbox_height_ratio,
                     center_x, center_y, left_ratio, center_ratio, right_ratio,
                     upper_ratio, middle_ratio, lower_ratio, edge_density,
                     connected_component_count, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                analysis.artworkId(),
                analysis.width(),
                analysis.height(),
                analysis.foregroundRatio(),
                analysis.bboxWidthRatio(),
                analysis.bboxHeightRatio(),
                analysis.centerX(),
                analysis.centerY(),
                analysis.leftRatio(),
                analysis.centerRatio(),
                analysis.rightRatio(),
                analysis.upperRatio(),
                analysis.middleRatio(),
                analysis.lowerRatio(),
                analysis.edgeDensity(),
                analysis.connectedComponentCount(),
                analysis.createdAt());
    }

    public Optional<ArtworkAnalysis> findByArtworkId(String artworkId) {
        List<ArtworkAnalysis> rows = jdbcTemplate.query(
                """
                SELECT artwork_id, width, height, foreground_ratio, bbox_width_ratio, bbox_height_ratio,
                       center_x, center_y, left_ratio, center_ratio, right_ratio,
                       upper_ratio, middle_ratio, lower_ratio, edge_density,
                       connected_component_count, created_at
                  FROM artwork_analysis
                 WHERE artwork_id = ?
                """,
                MAPPER,
                artworkId);
        return rows.stream().findFirst();
    }

    public int deleteByArtworkId(String artworkId) {
        return jdbcTemplate.update(
                "DELETE FROM artwork_analysis WHERE artwork_id = ?",
                artworkId);
    }
}
