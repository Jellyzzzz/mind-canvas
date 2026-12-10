package com.mindcanvas.service;

import com.mindcanvas.domain.AnalysisCase;
import com.mindcanvas.domain.Artwork;
import com.mindcanvas.domain.ArtworkAnalysis;
import com.mindcanvas.exception.AnalysisRejectedException;
import com.mindcanvas.exception.ConflictException;
import com.mindcanvas.exception.ImageServiceUnavailableException;
import com.mindcanvas.exception.ResourceNotFoundException;
import com.mindcanvas.repository.ArtworkAnalysisRepository;
import com.mindcanvas.repository.ArtworkRepository;
import com.mindcanvas.repository.CaseRepository;
import com.mindcanvas.repository.ReportRepository;
import com.mindcanvas.util.Ids;
import com.mindcanvas.util.Timestamps;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

@Service
public class ArtworkService {

    private static final Logger log = LoggerFactory.getLogger(ArtworkService.class);

    private final CaseRepository caseRepository;
    private final ArtworkRepository artworkRepository;
    private final ArtworkAnalysisRepository artworkAnalysisRepository;
    private final ReportRepository reportRepository;
    private final ImageValidator imageValidator;
    private final FileStorage fileStorage;
    private final ImageAnalysisClient imageAnalysisClient;
    private final TransactionTemplate transactionTemplate;

    public ArtworkService(
            CaseRepository caseRepository,
            ArtworkRepository artworkRepository,
            ArtworkAnalysisRepository artworkAnalysisRepository,
            ReportRepository reportRepository,
            ImageValidator imageValidator,
            FileStorage fileStorage,
            ImageAnalysisClient imageAnalysisClient,
            PlatformTransactionManager transactionManager) {
        this.caseRepository = caseRepository;
        this.artworkRepository = artworkRepository;
        this.artworkAnalysisRepository = artworkAnalysisRepository;
        this.reportRepository = reportRepository;
        this.imageValidator = imageValidator;
        this.fileStorage = fileStorage;
        this.imageAnalysisClient = imageAnalysisClient;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    public UploadResult upload(String rawCaseId, MultipartFile file) {
        String caseId = Ids.requireUuid(rawCaseId, "caseId");
        AnalysisCase analysisCase = caseRepository.findById(caseId)
                .orElseThrow(() -> new ResourceNotFoundException("Case 不存在: " + caseId));
        if (reportRepository.existsByCaseId(caseId)) {
            throw new ConflictException("报告已生成，禁止覆盖画作");
        }

        // All basic validation happens before any existing file/metadata changes.
        ValidatedImage image = imageValidator.validate(file);

        Artwork existing = artworkRepository.findByCaseId(caseId).orElse(null);
        boolean creating = existing == null;
        String artworkId = creating ? UUID.randomUUID().toString() : existing.id();
        String storageKey = "artworks/%s/%s/%s.%s".formatted(
                analysisCase.subjectId(), caseId, artworkId, image.extension());
        String previousStorageKey = existing == null ? null : existing.storageKey();
        boolean sameStorageKey = storageKey.equals(previousStorageKey);

        byte[] previousBytes = null;
        if (existing != null && sameStorageKey && fileStorage.exists(previousStorageKey)) {
            previousBytes = fileStorage.read(previousStorageKey);
        }

        Path tempFile = fileStorage.writeTemp(image.bytes());
        try {
            fileStorage.commit(tempFile, storageKey);
            transactionTemplate.executeWithoutResult(status -> {
                if (creating) {
                    artworkRepository.insert(new Artwork(
                            artworkId,
                            caseId,
                            storageKey,
                            image.originalFilename(),
                            image.contentType(),
                            image.bytes().length,
                            Timestamps.now()));
                } else {
                    artworkRepository.updateContentMetadata(
                            artworkId,
                            storageKey,
                            image.originalFilename(),
                            image.contentType(),
                            image.bytes().length);
                }
                // A new file invalidates any analysis of the previous file.
                artworkAnalysisRepository.deleteByArtworkId(artworkId);
            });
        } catch (RuntimeException e) {
            deleteTempQuietly(tempFile);
            restoreAfterFailedReplace(storageKey, previousBytes, sameStorageKey);
            throw e;
        }

        if (previousStorageKey != null && !sameStorageKey) {
            fileStorage.deleteQuietly(previousStorageKey);
        }

        try {
            AnalysisMetrics metrics = imageAnalysisClient.analyze(
                    image.bytes(), image.originalFilename(), image.contentType());
            ArtworkAnalysis analysis = toAnalysis(artworkId, metrics);
            artworkAnalysisRepository.insert(analysis);
            return new UploadResult(
                    creating, caseId, artworkId, image.originalFilename(),
                    image.contentType(), image.bytes().length, true, analysis, null);
        } catch (AnalysisRejectedException | ImageServiceUnavailableException e) {
            log.warn("Artwork analysis did not complete: {}", e.getMessage());
            return new UploadResult(
                    creating, caseId, artworkId, image.originalFilename(),
                    image.contentType(), image.bytes().length, false, null, e.getMessage());
        }
    }

    public RetryResult retryAnalysis(String rawArtworkId) {
        String artworkId = Ids.requireUuid(rawArtworkId, "artworkId");
        Artwork artwork = artworkRepository.findById(artworkId)
                .orElseThrow(() -> new ResourceNotFoundException("Artwork 不存在: " + artworkId));

        Optional<ArtworkAnalysis> existing = artworkAnalysisRepository.findByArtworkId(artworkId);
        if (existing.isPresent()) {
            return new RetryResult(artworkId, true, existing.get());
        }
        if (reportRepository.existsByCaseId(artwork.caseId())) {
            throw new ConflictException("报告已生成，禁止重新生成分析");
        }

        byte[] bytes = fileStorage.read(artwork.storageKey());
        AnalysisMetrics metrics = imageAnalysisClient.analyze(
                bytes, artwork.originalFilename(), artwork.contentType());
        ArtworkAnalysis analysis = toAnalysis(artworkId, metrics);
        artworkAnalysisRepository.insert(analysis);
        return new RetryResult(artworkId, true, analysis);
    }

    private void restoreAfterFailedReplace(String newStorageKey, byte[] previousBytes, boolean sameStorageKey) {
        try {
            if (sameStorageKey && previousBytes != null) {
                Path restore = fileStorage.writeTemp(previousBytes);
                fileStorage.commit(restore, newStorageKey);
                return;
            }
            if (!sameStorageKey) {
                fileStorage.deleteQuietly(newStorageKey);
            }
        } catch (RuntimeException e) {
            log.error("Failed to restore the previous artwork file after a database error", e);
        }
    }

    private void deleteTempQuietly(Path tempFile) {
        if (tempFile == null) {
            return;
        }
        try {
            Files.deleteIfExists(tempFile);
        } catch (IOException e) {
            log.warn("Failed to delete a temporary upload file", e);
        }
    }

    private ArtworkAnalysis toAnalysis(String artworkId, AnalysisMetrics metrics) {
        return new ArtworkAnalysis(
                artworkId,
                metrics.width(),
                metrics.height(),
                metrics.foregroundRatio(),
                metrics.bboxWidthRatio(),
                metrics.bboxHeightRatio(),
                metrics.centerX(),
                metrics.centerY(),
                metrics.leftRatio(),
                metrics.centerRatio(),
                metrics.rightRatio(),
                metrics.upperRatio(),
                metrics.middleRatio(),
                metrics.lowerRatio(),
                metrics.edgeDensity(),
                metrics.connectedComponentCount(),
                Timestamps.now());
    }

    public record UploadResult(
            boolean created,
            String caseId,
            String artworkId,
            String originalFilename,
            String contentType,
            long fileSize,
            boolean analysisReady,
            ArtworkAnalysis analysis,
            String analysisError) {
    }

    public record RetryResult(String artworkId, boolean analysisReady, ArtworkAnalysis analysis) {
    }
}
