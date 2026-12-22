package com.example.errordashboard.model;

import java.util.List;

public record ErrorLinesResponse(String fileId, long totalMatches, int limit, long offset,
                                List<String> lines) {
}
