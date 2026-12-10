package com.mindcanvas.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mindcanvas.exception.AnalysisRejectedException;
import com.mindcanvas.exception.ImageServiceUnavailableException;
import java.net.http.HttpClient;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/** HTTP client for the independently running FastAPI/OpenCV service. */
@Component
public class ImageAnalysisClient {

    private static final Logger log = LoggerFactory.getLogger(ImageAnalysisClient.class);

    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    public ImageAnalysisClient(
            @Value("${app.image-service.base-url}") String baseUrl,
            @Value("${app.image-service.connect-timeout-ms:3000}") long connectTimeoutMs,
            @Value("${app.image-service.read-timeout-ms:30000}") long readTimeoutMs,
            ObjectMapper objectMapper) {
        HttpClient httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofMillis(connectTimeoutMs))
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofMillis(readTimeoutMs));
        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(requestFactory)
                .build();
        this.objectMapper = objectMapper;
        log.info("Image analysis service base URL: {}", baseUrl);
    }

    public AnalysisMetrics analyze(byte[] imageBytes, String filename, String contentType) {
        ByteArrayResource resource = new ByteArrayResource(imageBytes) {
            @Override
            public String getFilename() {
                return filename == null || filename.isBlank() ? "artwork" : filename;
            }
        };
        HttpHeaders partHeaders = new HttpHeaders();
        partHeaders.setContentType(MediaType.parseMediaType(contentType));
        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("file", new HttpEntity<>(resource, partHeaders));

        AnalysisMetrics metrics;
        try {
            metrics = restClient.post()
                    .uri("/analyze")
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(body)
                    .retrieve()
                    .body(AnalysisMetrics.class);
        } catch (RestClientResponseException e) {
            String detail = extractDetail(e.getResponseBodyAsString(), e.getStatusText());
            if (e.getStatusCode().is4xxClientError()) {
                throw new AnalysisRejectedException(detail);
            }
            throw new ImageServiceUnavailableException(
                    "图像分析服务返回 " + e.getStatusCode().value() + ": " + detail, e);
        } catch (ResourceAccessException e) {
            throw new ImageServiceUnavailableException("图像分析服务不可用: " + e.getMessage(), e);
        } catch (RestClientException e) {
            throw new ImageServiceUnavailableException("调用图像分析服务失败: " + e.getMessage(), e);
        }

        if (metrics == null) {
            throw new ImageServiceUnavailableException("图像分析服务未返回指标");
        }
        validate(metrics);
        return metrics;
    }

    private void validate(AnalysisMetrics m) {
        boolean valid = m.width() > 0 && m.height() > 0 && m.connectedComponentCount() > 0;
        valid &= inUnitRange(m.foregroundRatio())
                && inUnitRange(m.bboxWidthRatio())
                && inUnitRange(m.bboxHeightRatio())
                && inUnitRange(m.centerX())
                && inUnitRange(m.centerY())
                && inUnitRange(m.leftRatio())
                && inUnitRange(m.centerRatio())
                && inUnitRange(m.rightRatio())
                && inUnitRange(m.upperRatio())
                && inUnitRange(m.middleRatio())
                && inUnitRange(m.lowerRatio())
                && inUnitRange(m.edgeDensity());
        valid &= approximatelyOne(m.leftRatio() + m.centerRatio() + m.rightRatio());
        valid &= approximatelyOne(m.upperRatio() + m.middleRatio() + m.lowerRatio());
        if (!valid) {
            throw new ImageServiceUnavailableException("图像分析服务返回的指标不满足约束");
        }
    }

    private boolean inUnitRange(double value) {
        return Double.isFinite(value) && value >= 0.0 && value <= 1.0;
    }

    private boolean approximatelyOne(double value) {
        return Math.abs(value - 1.0) <= 1e-6;
    }

    private String extractDetail(String responseBody, String fallback) {
        if (responseBody != null && !responseBody.isBlank()) {
            try {
                JsonNode node = objectMapper.readTree(responseBody);
                if (node.hasNonNull("detail")) {
                    JsonNode detail = node.get("detail");
                    return detail.isTextual() ? detail.asText() : detail.toString();
                }
            } catch (Exception ignored) {
                // fall through to raw body/fallback
            }
            return responseBody.length() > 500 ? responseBody.substring(0, 500) : responseBody;
        }
        return fallback == null ? "图像分析失败" : fallback;
    }
}
