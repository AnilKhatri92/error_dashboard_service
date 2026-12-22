package com.example.errordashboard;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.errordashboard.config.StorageProperties;
import com.example.errordashboard.repository.LogFileRepository;
import com.example.errordashboard.service.LogAnalyzer;
import com.example.errordashboard.service.LogFileService;
import com.example.errordashboard.storage.LogStorageService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

class UploadLimitTest {

    @Test
    void rejectsFilesLargerThanConfigured500MbLimitBeforeReadingContent() {
        StorageProperties properties = new StorageProperties();
        LogFileService service = new LogFileService(mock(LogFileRepository.class), mock(LogStorageService.class),
                mock(LogAnalyzer.class), properties, new ObjectMapper());
        MultipartFile oversized = mock(MultipartFile.class);
        when(oversized.isEmpty()).thenReturn(false);
        when(oversized.getSize()).thenReturn(properties.getUpload().getMaxFileSizeBytes() + 1);

        assertThatThrownBy(() -> service.upload(oversized)).isInstanceOf(MaxUploadSizeExceededException.class);
    }
}
