package com.example.excelibi.repository;

import com.example.excelibi.model.ExcelRow;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Date;
import java.sql.Time;
import java.sql.Timestamp;
import java.util.List;

/**
 * Performs DB2 for IBM i inserts.
 *
 * TABLE: MYLIB.MY_TABLE
 * Adjust the table name, library, and column names as needed.
 *
 * Expected DB2 column types:
 *   RECORD_DATE      DATE
 *   RECORD_TIME      TIME
 *   RECORD_TIMESTAMP TIMESTAMP
 *   RECORD_LONG      BIGINT
 */
@Repository
public class IbmiRepository {

    private static final Logger log = LoggerFactory.getLogger(IbmiRepository.class);

    // -------------------------------------------------------
    // Customize your table/library name here
    // -------------------------------------------------------
    private static final String INSERT_SQL =
            "INSERT INTO MYLIB.MY_TABLE " +
            "  (ID, NAME, DESCRIPTION, AMOUNT, " +
            "   RECORD_DATE, RECORD_TIME, RECORD_TIMESTAMP, RECORD_LONG, " +
            "   STATUS, CATEGORY) " +
            "VALUES " +
            "  (:id, :name, :description, :amount, " +
            "   :recordDate, :recordTime, :recordTimestamp, :recordLong, " +
            "   :status, :category)";

    private final NamedParameterJdbcTemplate namedJdbcTemplate;
    private final JdbcTemplate jdbcTemplate;

    public IbmiRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
        this.namedJdbcTemplate = new NamedParameterJdbcTemplate(jdbcTemplate);
    }

    /**
     * Inserts a single row into IBM i DB2.
     *
     * @param row the parsed Excel row
     * @return number of rows affected (should be 1)
     */
    @Transactional
    public int insert(ExcelRow row) {
        MapSqlParameterSource params = buildParams(row);
        log.debug("Inserting row {}: id={}", row.getRowNumber(), row.getId());
        return namedJdbcTemplate.update(INSERT_SQL, params);
    }

    /**
     * Bulk insert using a batch update for better performance.
     * All rows succeed or all fail (single transaction).
     *
     * @param rows list of parsed Excel rows
     * @return total number of rows inserted
     */
    @Transactional
    public int insertBatch(List<ExcelRow> rows) {
        MapSqlParameterSource[] batchParams = rows.stream()
                .map(this::buildParams)
                .toArray(MapSqlParameterSource[]::new);

        int[] results = namedJdbcTemplate.batchUpdate(INSERT_SQL, batchParams);

        int total = 0;
        for (int r : results) {
            total += r;
        }
        log.info("Batch insert completed: {} rows inserted", total);
        return total;
    }

    /**
     * Checks whether a row with the given ID already exists.
     * Useful for duplicate prevention before inserting.
     */
    public boolean existsById(String id) {
        String sql = "SELECT COUNT(*) FROM MYLIB.MY_TABLE WHERE ID = ?";
        Integer count = jdbcTemplate.queryForObject(sql, Integer.class, id);
        return count != null && count > 0;
    }

    // -------------------------------------------------------
    // Private helper
    // -------------------------------------------------------

    private MapSqlParameterSource buildParams(ExcelRow row) {
        MapSqlParameterSource params = new MapSqlParameterSource();
        params.addValue("id",              row.getId());
        params.addValue("name",            row.getName());
        params.addValue("description",     row.getDescription());
        params.addValue("amount",          row.getAmount());
        params.addValue("recordDate",      row.getRecordDate() != null
                                           ? Date.valueOf(row.getRecordDate()) : null);
        params.addValue("recordTime",      row.getRecordTime() != null
                                           ? Time.valueOf(row.getRecordTime()) : null);
        params.addValue("recordTimestamp", row.getRecordTimestamp() != null
                                           ? Timestamp.valueOf(row.getRecordTimestamp()) : null);
        params.addValue("recordLong",      row.getRecordLong());
        params.addValue("status",          row.getStatus());
        params.addValue("category",        row.getCategory());
        return params;
    }
}
