package com.mindcanvas.api;

import com.mindcanvas.api.dto.RetryAnalysisResponse;
import com.mindcanvas.api.dto.UploadArtworkResponse;
import com.mindcanvas.service.ArtworkService;
import com.mindcanvas.service.ArtworkService.RetryResult;
import com.mindcanvas.service.ArtworkService.UploadResult;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
public class ArtworkController {

    private final ArtworkService artworkService;

    public ArtworkController(ArtworkService artworkService) {
        this.artworkService = artworkService;
    }

    @PutMapping(value = "/cases/{caseId}/artwork", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<UploadArtworkResponse> uploadArtwork(
            @PathVariable String caseId,
            @RequestParam("file") MultipartFile file) {
        UploadResult result = artworkService.upload(caseId, file);
        UploadArtworkResponse response = new UploadArtworkResponse(
                result.caseId(),
                result.artworkId(),
                result.originalFilename(),
                result.contentType(),
                result.fileSize(),
                result.analysisReady(),
                AnalysisViewMapper.toMetrics(result.analysis()),
                result.analysisError());
        HttpStatus status = result.created() ? HttpStatus.CREATED : HttpStatus.OK;
        return ResponseEntity.status(status).body(response);
    }

    @PostMapping("/artworks/{artworkId}/analysis")
    public RetryAnalysisResponse retryAnalysis(@PathVariable String artworkId) {
        RetryResult result = artworkService.retryAnalysis(artworkId);
        return new RetryAnalysisResponse(
                result.artworkId(),
                result.analysisReady(),
                AnalysisViewMapper.toMetrics(result.analysis()));
    }
}
