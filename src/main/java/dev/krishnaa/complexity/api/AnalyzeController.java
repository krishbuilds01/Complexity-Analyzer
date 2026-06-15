package dev.krishnaa.complexity.api;

import dev.krishnaa.complexity.engine.Analyzer;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
public class AnalyzeController {

    private static final int MAX_CODE_LENGTH = 50_000;

    public record AnalyzeRequest(String code) {
    }

    @PostMapping("/api/analyze")
    public ResponseEntity<?> analyze(@RequestBody AnalyzeRequest request) {
        String code = request == null ? null : request.code();
        if (code == null || code.isBlank()) {
            return error(HttpStatus.BAD_REQUEST, "Paste some Java code first.");
        }
        if (code.length() > MAX_CODE_LENGTH) {
            return error(HttpStatus.BAD_REQUEST,
                    "Code is too large (limit " + MAX_CODE_LENGTH + " characters).");
        }
        try {
            return ResponseEntity.ok(Analyzer.analyze(code));
        } catch (Analyzer.ParseException e) {
            return error(HttpStatus.UNPROCESSABLE_ENTITY, e.getMessage());
        }
    }

    @GetMapping("/api/health")
    public Map<String, String> health() {
        return Map.of("status", "ok");
    }

    private ResponseEntity<Map<String, String>> error(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(Map.of("error", message));
    }
}
