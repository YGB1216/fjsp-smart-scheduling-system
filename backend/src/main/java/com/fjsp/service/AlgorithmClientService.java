package com.fjsp.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.util.Map;

/**
 * HTTP/JSON client bridging Java Spring Boot business backend and Python FastAPI algorithm engine.
 */
@Service
public class AlgorithmClientService {
    private final RestTemplate restTemplate;
    private final String baseUrl;

    public AlgorithmClientService(
            RestTemplate restTemplate,
            @Value("${app.algorithm-service.base-url:http://127.0.0.1:8000}") String baseUrl) {
        this.restTemplate = restTemplate;
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
    }

    public Map<String, Object> health() {
        return get("/health");
    }

    public Map<String, Object> listBenchmarks() {
        return get("/api/benchmarks");
    }

    public Map<String, Object> getBenchmark(String code) {
        return get("/api/benchmarks/" + code);
    }

    public Map<String, Object> runStaticSchedule(Map<String, Object> payload) {
        return post("/api/schedule/static", payload);
    }

    public Map<String, Object> validateSchedule(Map<String, Object> payload) {
        return post("/api/schedule/validate", payload);
    }

    public Map<String, Object> repairSchedule(Map<String, Object> payload) {
        return post("/api/schedule/repair", payload);
    }

    public Map<String, Object> runReschedule(Map<String, Object> payload) {
        return post("/api/schedule/reschedule", payload);
    }

    public Map<String, Object> runBenchmarkExperiment(Map<String, Object> payload) {
        return post("/api/benchmarks/experiment", payload);
    }

    private Map<String, Object> get(String path) {
        ResponseEntity<Map<String, Object>> resp = restTemplate.exchange(
                baseUrl + path,
                HttpMethod.GET,
                null,
                new ParameterizedTypeReference<>() {}
        );
        return resp.getBody();
    }

    private Map<String, Object> post(String path, Map<String, Object> payload) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        HttpEntity<Map<String, Object>> entity = new HttpEntity<>(payload, headers);
        ResponseEntity<Map<String, Object>> resp = restTemplate.exchange(
                baseUrl + path,
                HttpMethod.POST,
                entity,
                new ParameterizedTypeReference<>() {}
        );
        return resp.getBody();
    }
}
