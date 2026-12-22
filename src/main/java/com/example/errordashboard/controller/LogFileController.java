package com.example.errordashboard.controller;

import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.example.errordashboard.model.DashboardSummary;
import com.example.errordashboard.model.ErrorLinesResponse;
import com.example.errordashboard.model.LogFileResponse;
import com.example.errordashboard.service.LogFileService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

@RestController
@Tag(name = "Logs", description = "Upload and inspect stored log files")
public class LogFileController {

    private final LogFileService service;

    public LogFileController(LogFileService service) {
        this.service = service;
    }

    @PostMapping(path = "/api/logs/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Upload a log file (up to 500 MB)")
    public LogFileResponse upload(@RequestParam("file") MultipartFile file) {
        return service.upload(file);
    }

    @GetMapping("/api/logs")
    @Operation(summary = "List log files")
    public Page<LogFileResponse> list(@RequestParam(required = false) String search,
                                      @RequestParam(defaultValue = "0") @Min(0) int page,
                                      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
                                      @RequestParam(defaultValue = "uploadedAt") String sortBy,
                                      @RequestParam(defaultValue = "desc") String direction) {
        return service.list(search, page, size, sortBy, direction);
    }

    @GetMapping("/api/logs/summary")
    @Operation(summary = "Get dashboard totals")
    public DashboardSummary summary() {
        return service.summary();
    }

    @GetMapping("/api/logs/{id}")
    @Operation(summary = "Get log metadata and sampled errors")
    public LogFileResponse get(@PathVariable String id) {
        return service.get(id);
    }

    @GetMapping("/api/logs/{id}/errors")
    @Operation(summary = "Search and paginate matching log lines")
    public ErrorLinesResponse errors(@PathVariable String id,
                                     @RequestParam(required = false) String q,
                                     @RequestParam(required = false) String level,
                                     @RequestParam(defaultValue = "100") @Min(1) @Max(500) int limit,
                                     @RequestParam(defaultValue = "0") @Min(0) long offset) {
        return service.errors(id, q, level, limit, offset);
    }

    @DeleteMapping("/api/logs/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete a log file and its metadata")
    public void delete(@PathVariable String id) {
        service.delete(id);
    }
}
