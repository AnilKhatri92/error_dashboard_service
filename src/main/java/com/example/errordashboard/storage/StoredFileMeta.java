package com.example.errordashboard.storage;

public record StoredFileMeta(String storageKey, long sizeBytes, String sha256) {
}
