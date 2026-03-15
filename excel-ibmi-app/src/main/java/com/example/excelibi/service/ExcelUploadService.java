package com.example.excelibi.service;

import com.example.excelibi.model.ExcelRow;
import com.example.excelibi.model.UploadResult;
import com.example.excelibi.repository.IbmiRepository;
import com.example.excelibi.util.ExcelParser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Orchestrates streaming Excel parsing and chunked IBM i DB2 inserts.
 *
 * Memory strategy:
 *  - ExcelParser reads one row at a time via SAX streaming (no full workbook in heap).
 *  - Rows are accumulated into a chunk of configurable size, inserted as a batch,
 *    then discarded — so heap usage stays constant regardless of file size.
 *
 * Two strategies:
 *   1. processRowByRow  — continues on per-row failure, reports errors per row.
 *   2. processBatch     — chunked batch inserts; a chunk failure stops processing.
 */
@Service
public class ExcelUploadService {

    private static final Logger log = LoggerFactory.getLogger(ExcelUploadService.class);

    /** Number of rows per DB batch insert. Tune via excel.chunk-size in application.properties. */
    @Value("${excel.chunk-size:500}")
    private int chunkSize;

    private final ExcelParser excelParser;
    private final IbmiRepository ibmiRepository;

    public ExcelUploadService(ExcelParser excelParser, IbmiRepository ibmiRepository) {
        this.excelParser    = excelParser;
        this.ibmiRepository = ibmiRepository;
    }

    // -------------------------------------------------------
    // Strategy 1: Row-by-row with chunked inserts
    // -------------------------------------------------------

    public UploadResult processRowByRow(MultipartFile file) throws IOException {
        validateFile(file);

        List<UploadResult.RowError> errors = new ArrayList<>();
        int[] counters = {0, 0}; // [totalRows, successCount]

        List<ExcelRow> chunk = new ArrayList<>(chunkSize);

        excelParser.parseStreaming(file, row -> {
            counters[0]++;
            try {
                validateRow(row);

                if (ibmiRepository.existsById(row.getId())) {
                    log.warn("Row {} skipped — duplicate ID: {}", row.getRowNumber(), row.getId());
                    errors.add(errorOf(row.getRowNumber(), "Duplicate ID: " + row.getId()));
                    return;
                }

                chunk.add(row);

                if (chunk.size() >= chunkSize) {
                    counters[1] += flushChunk(chunk, errors);
                }

            } catch (Exception e) {
                log.error("Validation failed row {}: {}", row.getRowNumber(), e.getMessage());
                errors.add(errorOf(row.getRowNumber(), e.getMessage()));
            }
        });

        // Flush remaining rows
        if (!chunk.isEmpty()) {
            counters[1] += flushChunk(chunk, errors);
        }

        int total   = counters[0];
        int success = counters[1];
        int failed  = errors.size();

        return UploadResult.builder()
                .totalRows(total)
                .successCount(success)
                .failureCount(failed)
                .errors(errors)
                .message(buildSummaryMessage(total, success, failed))
                .build();
    }

    // -------------------------------------------------------
    // Strategy 2: Chunked batch — stops on first chunk failure
    // -------------------------------------------------------

    public UploadResult processBatch(MultipartFile file) throws IOException {
        validateFile(file);

        List<UploadResult.RowError> validationErrors = new ArrayList<>();
        List<ExcelRow> chunk = new ArrayList<>(chunkSize);
        int[] counters = {0, 0}; // [totalRows, successCount]

        excelParser.parseStreaming(file, row -> {
            counters[0]++;
            try {
                validateRow(row);
            } catch (IllegalArgumentException e) {
                validationErrors.add(errorOf(row.getRowNumber(), e.getMessage()));
                return;
            }
            chunk.add(row);

            if (chunk.size() >= chunkSize) {
                int inserted = ibmiRepository.insertBatch(new ArrayList<>(chunk));
                counters[1] += inserted;
                chunk.clear();
                log.info("Batch chunk inserted: {} rows (total so far: {})", inserted, counters[1]);
            }
        });

        // Early exit if validation errors found
        if (!validationErrors.isEmpty()) {
            return UploadResult.builder()
                    .totalRows(counters[0])
                    .successCount(0)
                    .failureCount(validationErrors.size())
                    .errors(validationErrors)
                    .message("Validation failed — no rows were inserted.")
                    .build();
        }

        // Flush final chunk
        if (!chunk.isEmpty()) {
            int inserted = ibmiRepository.insertBatch(new ArrayList<>(chunk));
            counters[1] += inserted;
            chunk.clear();
        }

        return UploadResult.builder()
                .totalRows(counters[0])
                .successCount(counters[1])
                .failureCount(0)
                .message("Batch insert successful: " + counters[1] + " rows inserted.")
                .build();
    }

    // -------------------------------------------------------
    // Private helpers
    // -------------------------------------------------------

    /** Inserts a chunk and returns the number of successfully inserted rows. */
    private int flushChunk(List<ExcelRow> chunk, List<UploadResult.RowError> errors) {
        try {
            int inserted = ibmiRepository.insertBatch(new ArrayList<>(chunk));
            log.debug("Chunk of {} rows inserted", inserted);
            chunk.clear();
            return inserted;
        } catch (Exception e) {
            log.error("Chunk batch failed, falling back to row-by-row for {} rows: {}",
                    chunk.size(), e.getMessage());
            // Retry row by row so we capture exactly which rows failed
            int success = 0;
            for (ExcelRow row : chunk) {
                try {
                    ibmiRepository.insert(row);
                    success++;
                } catch (Exception ex) {
                    log.error("Row {} insert failed: {}", row.getRowNumber(), ex.getMessage());
                    errors.add(errorOf(row.getRowNumber(), ex.getMessage()));
                }
            }
            chunk.clear();
            return success;
        }
    }

    private void validateFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Uploaded file is empty.");
        }
        String filename = file.getOriginalFilename();
        if (filename == null ||
            (!filename.toLowerCase().endsWith(".xlsx") &&
             !filename.toLowerCase().endsWith(".xls"))) {
            throw new IllegalArgumentException("Only .xls and .xlsx files are supported.");
        }
    }

    private void validateRow(ExcelRow row) {
        if (row.getId() == null || row.getId().isEmpty()) {
            throw new IllegalArgumentException("ID is required.");
        }
        if (row.getName() == null || row.getName().isEmpty()) {
            throw new IllegalArgumentException("Name is required.");
        }
        if (row.getAmount() != null && row.getAmount().signum() < 0) {
            throw new IllegalArgumentException("Amount cannot be negative.");
        }
    }

    private UploadResult.RowError errorOf(int rowNumber, String message) {
        return UploadResult.RowError.builder()
                .rowNumber(rowNumber)
                .errorMessage(message)
                .build();
    }

    private String buildSummaryMessage(int total, int success, int failures) {
        if (failures == 0) return "All " + total + " rows inserted successfully.";
        return success + " of " + total + " rows inserted; " + failures + " failed.";
    }
}

