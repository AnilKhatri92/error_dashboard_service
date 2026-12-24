package com.example.errordashboard;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.errordashboard.repository.LogFileRepository;
import com.example.errordashboard.storage.LogStorageService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:errordashboard;DB_CLOSE_DELAY=-1",
        "app.storage.local.base-dir=target/test-log-storage",
        "app.security.password=test-password"
})
class LogFileApiIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired LogFileRepository repository;
    @Autowired LogStorageService storage;

    @Test
    void protectsApiAndRequiresCsrfForMutations() throws Exception {
        mockMvc.perform(get("/api/logs")).andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/logs/{id}", "00000000-0000-0000-0000-000000000000")
                .with(httpBasic("admin", "test-password")))
                .andExpect(status().isForbidden());
    }

    @Test
    void uploadsScansPersistsAndDeletesFileAndMetadata() throws Exception {
        byte[] content = "INFO startup\nINFO database message contains ERROR in its payload\nERROR database unavailable\n\tat com.example.DatabaseService.connect(DatabaseService.java:42)\nWARN retrying\nFATAL shutdown\n"
                .getBytes(StandardCharsets.UTF_8);
        MockMultipartFile upload = new MockMultipartFile("file", "service.log", "text/plain", content);

        MvcResult result = mockMvc.perform(multipart("/api/logs/upload").file(upload)
                .with(httpBasic("admin", "test-password")).with(csrf()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.originalFilename").value("service.log"))
                .andExpect(jsonPath("$.sizeBytes").value(content.length))
                .andExpect(jsonPath("$.errorCount").value(2))
                .andExpect(jsonPath("$.warnCount").value(1))
                .andExpect(jsonPath("$.fatalCount").value(1))
                .andReturn();
        JsonNode created = objectMapper.readTree(result.getResponse().getContentAsString());
        String id = created.get("id").asText();
        var metadata = repository.findById(id).orElseThrow();
        String storageKey = metadata.getStorageKey();

        mockMvc.perform(get("/api/logs").with(httpBasic("admin", "test-password"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));
        mockMvc.perform(get("/api/logs/summary").with(httpBasic("admin", "test-password"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalFiles").value(1))
                .andExpect(jsonPath("$.totalStorageBytes").value(content.length))
                .andExpect(jsonPath("$.totalErrorLines").value(2));
        mockMvc.perform(get("/api/logs/{id}/errors", id).param("level", "WARN")
                .with(httpBasic("admin", "test-password")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalMatches").value(1));
        mockMvc.perform(get("/api/logs/{id}/errors", id).param("level", "ERROR")
                .with(httpBasic("admin", "test-password")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalMatches").value(1))
                .andExpect(jsonPath("$.lines.length()").value(1))
                .andExpect(jsonPath("$.lines[0]").value("ERROR database unavailable"));
        mockMvc.perform(get("/api/logs/{id}/errors", id).param("level", "INFO")
                .with(httpBasic("admin", "test-password")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalMatches").value(2));

        mockMvc.perform(delete("/api/logs/{id}", id).with(httpBasic("admin", "test-password")).with(csrf()))
                .andExpect(status().isNoContent());
        assertThat(repository.findById(id)).isEmpty();
        assertThat(storage.exists(storageKey)).isFalse();
    }

    @Test
    void rejectsPathTraversalFilename() throws Exception {
        MockMultipartFile upload = new MockMultipartFile("file", "../outside.log", "text/plain",
                "ERROR should not be stored".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/api/logs/upload").file(upload)
                .with(httpBasic("admin", "test-password")).with(csrf()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Invalid request"));
        assertThat(repository.count()).isZero();
    }
}
