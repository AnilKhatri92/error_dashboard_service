package com.example.errordashboard.model;

import java.util.List;

public record ErrorSummary(long errorCount, long warnCount, long fatalCount, List<String> samples) {
}
