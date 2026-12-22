package com.example.errordashboard.config;

import java.nio.file.Path;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app")
public class StorageProperties {

    private final Storage storage = new Storage();
    private final Upload upload = new Upload();

    public Storage getStorage() {
        return storage;
    }

    public Upload getUpload() {
        return upload;
    }

    public static class Storage {
        private final Local local = new Local();

        public Local getLocal() {
            return local;
        }
    }

    public static class Local {
        private Path baseDir = Path.of("./data/log-storage");

        public Path getBaseDir() {
            return baseDir;
        }

        public void setBaseDir(Path baseDir) {
            this.baseDir = baseDir;
        }
    }

    public static class Upload {
        private long maxFileSizeBytes = 524_288_000L;
        private String allowedExtensions = "log,txt,json,gz";

        public long getMaxFileSizeBytes() {
            return maxFileSizeBytes;
        }

        public void setMaxFileSizeBytes(long maxFileSizeBytes) {
            this.maxFileSizeBytes = maxFileSizeBytes;
        }

        public String getAllowedExtensions() {
            return allowedExtensions;
        }

        public void setAllowedExtensions(String allowedExtensions) {
            this.allowedExtensions = allowedExtensions;
        }

        public Set<String> allowedExtensionSet() {
            return Stream.of(allowedExtensions.split(","))
                    .map(String::trim)
                    .map(value -> value.toLowerCase(java.util.Locale.ROOT))
                    .filter(value -> !value.isBlank())
                    .collect(Collectors.toUnmodifiableSet());
        }
    }
}
