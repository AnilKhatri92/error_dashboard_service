package com.example.errordashboard.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

import org.springframework.stereotype.Component;

import com.example.errordashboard.exception.StorageOperationException;
import com.example.errordashboard.model.ErrorSummary;
import com.example.errordashboard.storage.LogStorageService;

@Component
public class LogAnalyzer {

    private static final int SAMPLE_LIMIT = 50;
    private static final int MAX_CAPTURED_LINE_CHARS = 16_384;
    private static final int MAX_STACK_CONTEXT_LINES = 10;
        private static final Pattern LEVEL_PATTERN = Pattern.compile(
            "\\b(ERROR|WARN(?:ING)?|FATAL|EXCEPTION|INFO|DEBUG|TRACE)\\b", Pattern.CASE_INSENSITIVE);
    private final LogStorageService storage;

    public LogAnalyzer(LogStorageService storage) {
        this.storage = storage;
    }

    public ErrorSummary summarize(String storageKey) {
        long errors = 0;
        long warnings = 0;
        long fatals = 0;
        Deque<String> samples = new ArrayDeque<>(SAMPLE_LIMIT);
        try (InputStream stream = openTextStream(storageKey);
             Reader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            long[] counts = new long[3];
            scanLines(reader, "", line -> {
                if (line.isFatalLine()) counts[2]++;
                if (line.isErrorLine()) {
                    counts[0]++;
                    if (samples.size() == SAMPLE_LIMIT) samples.removeFirst();
                    samples.addLast(line.text());
                }
                if (line.isWarningLine()) counts[1]++;
            });
            errors = counts[0];
            warnings = counts[1];
            fatals = counts[2];
            return new ErrorSummary(errors, warnings, fatals, List.copyOf(samples));
        } catch (IOException ex) {
            throw new StorageOperationException("Unable to scan stored log file", ex);
        }
    }

    public FilteredLines filter(String storageKey, String query, String level, int limit, long offset) {
        String needle = query == null ? "" : query.toLowerCase(Locale.ROOT);
        String targetLevel = level == null ? "" : level.toUpperCase(Locale.ROOT);
        List<String> page = new ArrayList<>(limit);
        long matched = 0;
        if (needle.length() > 256) throw new IllegalArgumentException("Search query must be 256 characters or fewer");
        if (!List.of("", "ERROR", "WARN", "WARNING", "FATAL", "EXCEPTION", "INFO", "DEBUG", "TRACE")
                .contains(targetLevel)) {
            throw new IllegalArgumentException("Unsupported log level");
        }
        try (InputStream stream = openTextStream(storageKey);
             Reader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            long[] matchCount = {0};
            boolean[] includeStackTrace = {false};
            int[] stackContextCount = {0};
            scanLines(reader, needle, line -> {
                if (line.stackFrame()) {
                    if (includeStackTrace[0] && stackContextCount[0] < MAX_STACK_CONTEXT_LINES) {
                        page.add(line.text());
                        stackContextCount[0]++;
                    }
                    return;
                }
                includeStackTrace[0] = false;
                if ((!needle.isEmpty() && !line.queryMatch()) || !matchesLevel(line, targetLevel)) return;
                if (matchCount[0] >= offset && matchCount[0] < offset + limit) {
                    page.add(line.text());
                    includeStackTrace[0] = true;
                    stackContextCount[0] = 0;
                }
                matchCount[0]++;
            });
            matched = matchCount[0];
            return new FilteredLines(matched, List.copyOf(page));
        } catch (IOException ex) {
            throw new StorageOperationException("Unable to read stored log lines", ex);
        }
    }

    private boolean matchesLevel(ScannedLine line, String level) {
        return switch (level) {
            case "ERROR" -> line.detectedLevel().equals("ERROR")
                || (line.detectedLevel().isEmpty() && line.errorLevel());
            case "WARN", "WARNING" -> line.detectedLevel().equals("WARN")
                || line.detectedLevel().equals("WARNING")
                || (line.detectedLevel().isEmpty() && line.warn());
            case "FATAL" -> line.detectedLevel().equals("FATAL")
                    || (line.detectedLevel().isEmpty() && line.fatal());
            case "EXCEPTION" -> line.detectedLevel().equals("EXCEPTION")
                    || (line.detectedLevel().isEmpty() && line.exception());
            case "INFO", "DEBUG", "TRACE" -> line.detectedLevel().equals(level);
            case "" -> true;
            default -> false;
        };
    }

    private String detectLevel(String text) {
        var matcher = LEVEL_PATTERN.matcher(text);
        return matcher.find() ? matcher.group(1).toUpperCase(Locale.ROOT) : "";
    }

    private void scanLines(Reader reader, String query, java.util.function.Consumer<ScannedLine> consumer)
            throws IOException {
        char[] chunk = new char[8192];
        StringBuilder captured = new StringBuilder();
        StringBuilder tail = new StringBuilder();
        String queryLower = query.toLowerCase(Locale.ROOT);
        int windowSize = Math.max(queryLower.length(), "throwable".length());
        boolean[] matches = {false, false, false, false, queryLower.isEmpty()};
        boolean truncated = false;
        int count;
        while ((count = reader.read(chunk)) != -1) {
            int segmentStart = 0;
            for (int i = 0; i <= count; i++) {
                if (i != count && chunk[i] != '\n') continue;
                String segment = new String(chunk, segmentStart, i - segmentStart);
                truncated |= captured.length() + segment.length() > MAX_CAPTURED_LINE_CHARS;
                appendBounded(captured, segment);
                String probe = tail + segment.toLowerCase(Locale.ROOT);
                matches[0] |= probe.contains("error");
                matches[1] |= probe.contains("warn");
                matches[2] |= probe.contains("fatal");
                matches[3] |= probe.contains("exception") || probe.contains("throwable");
                matches[4] |= !queryLower.isEmpty() && probe.contains(queryLower);
                tail.setLength(0);
                if (probe.length() > windowSize) tail.append(probe, probe.length() - windowSize, probe.length());
                else tail.append(probe);

                if (i != count) {
                    if (captured.length() > 0 && captured.charAt(captured.length() - 1) == '\r') {
                        captured.setLength(captured.length() - 1);
                    }
                    emitLine(consumer, captured, truncated, matches);
                    captured.setLength(0);
                    tail.setLength(0);
                    truncated = false;
                    matches = new boolean[]{false, false, false, false, queryLower.isEmpty()};
                }
                segmentStart = i + 1;
            }
        }
        if (captured.length() > 0 || truncated || matches[0] || matches[1] || matches[2] || matches[3]) {
            emitLine(consumer, captured, truncated, matches);
        }
    }

    private void appendBounded(StringBuilder captured, String segment) {
        int remaining = MAX_CAPTURED_LINE_CHARS - captured.length();
        if (remaining > 0) captured.append(segment, 0, Math.min(segment.length(), remaining));
    }

    private void emitLine(java.util.function.Consumer<ScannedLine> consumer, StringBuilder captured,
                          boolean truncated, boolean[] matches) {
        String text = captured.toString() + (truncated ? " … [line truncated]" : "");
        String detectedLevel = detectLevel(text);
        consumer.accept(new ScannedLine(text, matches[0] || matches[2] || matches[3],
            matches[1], matches[2], matches[3], matches[4], matches[0], detectedLevel,
            text.stripLeading().startsWith("at ") || text.stripLeading().startsWith("Caused by:")));
    }

    private record ScannedLine(String text, boolean error, boolean warn, boolean fatal,
                       boolean exception, boolean queryMatch, boolean errorLevel, String detectedLevel,
                       boolean stackFrame) {
        private boolean isErrorLine() {
            return detectedLevel.isEmpty() ? error || fatal || exception
                    : detectedLevel.equals("ERROR") || detectedLevel.equals("FATAL")
                            || detectedLevel.equals("EXCEPTION");
        }

        private boolean isWarningLine() {
            return detectedLevel.isEmpty() ? warn
                    : detectedLevel.equals("WARN") || detectedLevel.equals("WARNING");
        }

        private boolean isFatalLine() {
            return detectedLevel.isEmpty() ? fatal : detectedLevel.equals("FATAL");
        }
    }

    private InputStream openTextStream(String storageKey) throws IOException {
        InputStream stream = storage.openStream(storageKey);
        if (storageKey.toLowerCase(Locale.ROOT).endsWith(".gz")) {
            try {
                return new GZIPInputStream(stream);
            } catch (IOException ex) {
                stream.close();
                throw ex;
            }
        }
        return stream;
    }

    public record FilteredLines(long totalMatches, List<String> lines) {
    }
}
