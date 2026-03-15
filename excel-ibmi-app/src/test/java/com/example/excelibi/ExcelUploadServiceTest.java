package com.example.excelibi;

import com.example.excelibi.model.ExcelRow;
import com.example.excelibi.model.UploadResult;
import com.example.excelibi.repository.IbmiRepository;
import com.example.excelibi.service.ExcelUploadService;
import com.example.excelibi.util.ExcelParser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ExcelUploadServiceTest {

    @Mock
    private ExcelParser excelParser;

    @Mock
    private IbmiRepository ibmiRepository;

    @InjectMocks
    private ExcelUploadService uploadService;

    private MockMultipartFile mockFile;
    private List<ExcelRow> sampleRows;

    @BeforeEach
    void setUp() {
        mockFile = new MockMultipartFile(
                "file", "test.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                new byte[]{1, 2, 3} // dummy bytes
        );

        sampleRows = Arrays.asList(
                ExcelRow.builder()
                        .rowNumber(2).id("001").name("Alice")
                        .amount(new BigDecimal("100.00"))
                        .recordDate(LocalDate.now())
                        .recordTime(LocalTime.of(9, 30, 0))
                        .recordTimestamp(LocalDateTime.now())
                        .recordLong(1234567890L)
                        .status("ACTIVE").build(),
                ExcelRow.builder()
                        .rowNumber(3).id("002").name("Bob")
                        .amount(new BigDecimal("200.00"))
                        .recordDate(LocalDate.now())
                        .recordTime(LocalTime.of(14, 0, 0))
                        .recordTimestamp(LocalDateTime.now())
                        .recordLong(9876543210L)
                        .status("ACTIVE").build()
        );
    }

    @Test
    void processRowByRow_allSuccess() throws IOException {
        when(excelParser.parse(any())).thenReturn(sampleRows);
        when(ibmiRepository.existsById(anyString())).thenReturn(false);
        when(ibmiRepository.insert(any(ExcelRow.class))).thenReturn(1);

        UploadResult result = uploadService.processRowByRow(mockFile);

        assertEquals(2, result.getTotalRows());
        assertEquals(2, result.getSuccessCount());
        assertEquals(0, result.getFailureCount());
        assertTrue(result.getErrors().isEmpty());
        verify(ibmiRepository, times(2)).insert(any(ExcelRow.class));
    }

    @Test
    void processRowByRow_skipsDuplicate() throws IOException {
        when(excelParser.parse(any())).thenReturn(sampleRows);
        when(ibmiRepository.existsById("001")).thenReturn(true);
        when(ibmiRepository.existsById("002")).thenReturn(false);
        when(ibmiRepository.insert(any(ExcelRow.class))).thenReturn(1);

        UploadResult result = uploadService.processRowByRow(mockFile);

        assertEquals(2, result.getTotalRows());
        assertEquals(1, result.getSuccessCount());
        assertEquals(1, result.getFailureCount());
        assertEquals(1, result.getErrors().size());
        assertTrue(result.getErrors().get(0).getErrorMessage().contains("Duplicate"));
    }

    @Test
    void processBatch_allSuccess() throws IOException {
        when(excelParser.parse(any())).thenReturn(sampleRows);
        when(ibmiRepository.insertBatch(anyList())).thenReturn(2);

        UploadResult result = uploadService.processBatch(mockFile);

        assertEquals(2, result.getTotalRows());
        assertEquals(2, result.getSuccessCount());
        assertEquals(0, result.getFailureCount());
        verify(ibmiRepository, times(1)).insertBatch(sampleRows);
    }

    @Test
    void uploadBatch_invalidFile_throwsException() {
        MockMultipartFile emptyFile = new MockMultipartFile(
                "file", "test.txt", "text/plain", new byte[0]);
        assertThrows(IllegalArgumentException.class,
                () -> uploadService.processBatch(emptyFile));
    }
}
