package com.example.excelibi.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * Represents a single row read from the Excel file.
 * Adjust fields to match your actual Excel columns.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ExcelRow {

    // -------------------------------------------------------
    // Customize these fields to match your Excel columns
    // -------------------------------------------------------
    private String id;
    private String name;
    private String description;
    private BigDecimal amount;

    // --- Date / Time fields ---
    /** Maps to a DB2 DATE column (YYYY-MM-DD). */
    private LocalDate recordDate;

    /** Maps to a DB2 TIME column (HH:MM:SS). */
    private LocalTime recordTime;

    /** Maps to a DB2 TIMESTAMP column (YYYY-MM-DD HH:MM:SS.ffffff). */
    private LocalDateTime recordTimestamp;

    // --- Numeric fields ---
    /** Maps to a DB2 BIGINT column. */
    private Long recordLong;

    private String status;
    private String category;

    // Row number in Excel (for error reporting)
    private int rowNumber;
}
