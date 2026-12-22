package com.example.errordashboard.model;

public record DashboardSummary(long totalFiles, long totalStorageBytes, long totalErrorLines,
                               long quotaBytes) {
}
