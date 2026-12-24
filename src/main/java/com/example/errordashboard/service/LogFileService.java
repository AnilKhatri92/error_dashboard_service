package com.example.errordashboard.service;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.example.errordashboard.config.StorageProperties;
import com.example.errordashboard.exception.InvalidUploadException;
import com.example.errordashboard.exception.ResourceNotFoundException;
import com.example.errordashboard.model.DashboardSummary;
import com.example.errordashboard.model.ErrorLinesResponse;
import com.example.errordashboard.model.ErrorSummary;
import com.example.errordashboard.model.LogFile;
import com.example.errordashboard.model.LogFileResponse;
import com.example.errordashboard.model.LogStatus;
import com.example.errordashboard.repository.LogFileRepository;
import com.example.errordashboard.storage.LogStorageService;
import com.example.errordashboard.storage.StoredFileMeta;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

@Service
public class LogFileService {

    private final LogFileRepository repository;
    private final LogStorageService storage;
    private final LogAnalyzer analyzer;
    private final StorageProperties properties;
    private final ObjectMapper objectMapper;

    public LogFileService(LogFileRepository repository, LogStorageService storage, LogAnalyzer analyzer,
                          StorageProperties properties, ObjectMapper objectMapper) {
        this.repository = repository;
        this.storage = storage;
        this.analyzer = analyzer;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public LogFileResponse upload(MultipartFile file) {
        if (file == null || file.isEmpty()) throw new InvalidUploadException("Choose a non-empty log file");
        if (file.getSize() > properties.getUpload().getMaxFileSizeBytes()) {
            throw new org.springframework.web.multipart.MaxUploadSizeExceededException(
                    properties.getUpload().getMaxFileSizeBytes());
        }
        String originalName = file.getOriginalFilename();
        String filename = sanitizeFilename(originalName);
        validateExtension(filename);
        validateContentType(file.getContentType());

        String id = UUID.randomUUID().toString();
        StoredFileMeta stored;
        try (InputStream content = file.getInputStream()) {
            stored = storage.store(id, filename, content, file.getSize());
        } catch (IOException ex) {
            throw new InvalidUploadException("Unable to read uploaded file");
        }

        try {
            ErrorSummary summary = analyzer.summarize(stored.storageKey());
            LogFile log = new LogFile();
            log.setId(id);
            log.setOriginalFilename(filename);
            log.setStorageKey(stored.storageKey());
            log.setSizeBytes(stored.sizeBytes());
            log.setSha256(stored.sha256());
            log.setStatus(LogStatus.READY);
            log.setErrorCount(summary.errorCount());
            log.setWarnCount(summary.warnCount());
            log.setFatalCount(summary.fatalCount());
            log.setSampleErrors(writeSamples(summary.samples()));
            return toResponse(repository.saveAndFlush(log));
        } catch (RuntimeException ex) {
            storage.delete(stored.storageKey());
            throw ex;
        }
    }

    @Transactional(readOnly = true)
    public Page<LogFileResponse> list(String search, int page, int size, String sortBy, String direction) {
        if (page < 0 || size < 1 || size > 100) throw new InvalidUploadException("Page must be >= 0 and size must be 1..100");
        if (search != null && search.length() > 256) {
            throw new InvalidUploadException("Search query must be 256 characters or fewer");
        }
        String property = switch (sortBy == null ? "uploadedAt" : sortBy) {
            case "name" -> "originalFilename";
            case "size" -> "sizeBytes";
            case "errors" -> "errorCount";
            case "uploadedAt" -> "uploadedAt";
            default -> throw new InvalidUploadException("Unsupported sort field");
        };
        Sort.Direction sortDirection = "asc".equalsIgnoreCase(direction) ? Sort.Direction.ASC : Sort.Direction.DESC;
        Pageable pageable = PageRequest.of(page, size, Sort.by(sortDirection, property));
        Page<LogFile> files = search == null || search.isBlank()
                ? repository.findAll(pageable)
                : repository.findByOriginalFilenameContainingIgnoreCase(search.trim(), pageable);
        return files.map(this::toResponse);
    }

    @Transactional(readOnly = true)
    public LogFileResponse get(String id) {
        return toResponse(find(id));
    }

    @Transactional(readOnly = true)
    public ErrorLinesResponse errors(String id, String query, String level, int limit, long offset) {
        if (limit < 1 || limit > 500 || offset < 0) throw new InvalidUploadException("limit must be 1..500 and offset must be >= 0");
        LogFile file = find(id);
        LogAnalyzer.FilteredLines result = analyzer.filter(file.getStorageKey(), query, level, limit, offset);
        return new ErrorLinesResponse(id, result.totalMatches(), limit, offset, result.lines());
    }

    @Transactional(readOnly = true)
    public DashboardSummary summary() {
        Object[] result = repository.summarize().get(0);
        return new DashboardSummary(((Number) result[2]).longValue(), ((Number) result[0]).longValue(),
                ((Number) result[1]).longValue(), properties.getUpload().getMaxFileSizeBytes());
    }

    @Transactional
    public void delete(String id) {
        LogFile file = find(id);
        storage.delete(file.getStorageKey());
        repository.delete(file);
    }

    private LogFile find(String id) {
        return repository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Log file not found"));
    }

    private LogFileResponse toResponse(LogFile file) {
        List<String> samples;
        try {
            samples = objectMapper.readValue(file.getSampleErrors(), new TypeReference<>() { });
        } catch (JsonProcessingException ex) {
            samples = List.of();
        }
        return new LogFileResponse(file.getId(), file.getOriginalFilename(), file.getSizeBytes(), file.getSha256(),
                file.getUploadedAt(), file.getStatus(), file.getErrorCount(), file.getWarnCount(), file.getFatalCount(), samples);
    }

    private String writeSamples(List<String> samples) {
        try {
            return objectMapper.writeValueAsString(samples);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Unable to serialize error samples", ex);
        }
    }

    private String sanitizeFilename(String originalName) {
        if (originalName == null || originalName.isBlank()) throw new InvalidUploadException("Filename is required");
        if (originalName.indexOf('\0') >= 0 || originalName.chars().anyMatch(Character::isISOControl)) {
            throw new InvalidUploadException("Filename contains invalid control characters");
        }
        String normalized = originalName.replace('\\', '/');
        for (String segment : normalized.split("/")) {
            if (segment.equals("..")) throw new InvalidUploadException("Path traversal is not allowed in filenames");
        }
        String filename = normalized.substring(normalized.lastIndexOf('/') + 1).trim();
        if (filename.isBlank() || filename.equals(".") || filename.length() > 255) {
            throw new InvalidUploadException("Filename is invalid or too long");
        }
        return filename;
    }

    private void validateExtension(String filename) {
        int dot = filename.lastIndexOf('.');
        String extension = dot < 0 ? "" : filename.substring(dot + 1).toLowerCase(Locale.ROOT);
        if (!properties.getUpload().allowedExtensionSet().contains(extension)) {
            throw new InvalidUploadException("Allowed file extensions: " + properties.getUpload().getAllowedExtensions());
        }
    }

    private void validateContentType(String contentType) {
        if (contentType == null || contentType.isBlank() || contentType.equalsIgnoreCase("application/octet-stream")) return;
        String type = contentType.toLowerCase(Locale.ROOT);
        if (!(type.equals("text/plain") || type.equals("text/x-log") || type.equals("application/json")
            || type.equals("application/gzip") || type.equals("application/x-gzip"))) {
            throw new InvalidUploadException("Unsupported content type for a log file");
        }
    }
}
