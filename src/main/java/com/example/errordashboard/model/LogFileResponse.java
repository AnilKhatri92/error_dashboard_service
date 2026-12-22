package com.example.errordashboard.model;

import java.time.Instant;
import java.util.List;

public record LogFileResponse(String id, String originalFilename, long sizeBytes, String sha256,
                              Instant uploadedAt, LogStatus status, long errorCount, long warnCount,
                              long fatalCount, List<String> sampleErrors) {
}
