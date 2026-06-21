package com.example.tradedata.infrastructure.persistence.jdbc;

import com.example.tradedata.application.port.out.KLineBatchSink;
import com.example.tradedata.domain.model.StandardKLine;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;

@Repository
public class BatchKLineRepository implements KLineBatchSink {

    /*
     * DDL reference:
     *
     * CREATE TABLE standard_kline_data (
     *     id BIGSERIAL PRIMARY KEY,
     *     stock_code VARCHAR(20) NOT NULL,
     *     stock_name VARCHAR(50),
     *     trade_date DATE NOT NULL,
     *     kline_interval VARCHAR(20) NOT NULL,
     *     open_price NUMERIC(10, 2) NOT NULL,
     *     close_price NUMERIC(10, 2) NOT NULL,
     *     high_price NUMERIC(10, 2) NOT NULL,
     *     low_price NUMERIC(10, 2) NOT NULL,
     *     volume NUMERIC(20, 4),
     *     turnover_amount NUMERIC(20, 4),
     *     turnover_rate NUMERIC(10, 4),
     *     source VARCHAR(64),
     *     received_at TIMESTAMP,
     *     created_at TIMESTAMP,
     *     updated_at TIMESTAMP
     * );
     *
     * CREATE UNIQUE INDEX uk_standard_kline_data_scope
     *     ON standard_kline_data (stock_code, trade_date, kline_interval);
     */
    private static final Logger log = LoggerFactory.getLogger(BatchKLineRepository.class);
    private static final int OFFER_TIMEOUT_SECONDS = 2;

    private static final String UPSERT_SQL = """
            insert into standard_kline_data (
                stock_code,
                stock_name,
                trade_date,
                kline_interval,
                open_price,
                close_price,
                high_price,
                low_price,
                volume,
                turnover_amount,
                turnover_rate,
                source,
                received_at,
                created_at,
                updated_at
            ) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, current_timestamp, current_timestamp)
            on conflict (stock_code, trade_date, kline_interval)
            do update set
                stock_name = excluded.stock_name,
                open_price = excluded.open_price,
                close_price = excluded.close_price,
                high_price = excluded.high_price,
                low_price = excluded.low_price,
                volume = excluded.volume,
                turnover_amount = excluded.turnover_amount,
                turnover_rate = excluded.turnover_rate,
                source = excluded.source,
                received_at = excluded.received_at,
                updated_at = current_timestamp
            """;

    private final DataSource dataSource;
    private final LinkedBlockingQueue<StandardKLine> queue;
    private final int flushSize;
    private final Duration flushInterval;
    private final ExecutorService flusherExecutor;
    private final AtomicBoolean running = new AtomicBoolean(false);

    public BatchKLineRepository(
            DataSource dataSource,
            @Value("${market.batch.queue-capacity:200000}") int queueCapacity,
            @Value("${market.batch.flush-size:1000}") int flushSize,
            @Value("${market.batch.flush-interval-ms:200}") long flushIntervalMillis
    ) {
        this.dataSource = dataSource;
        this.queue = new LinkedBlockingQueue<>(Math.max(1, queueCapacity));
        this.flushSize = Math.max(1, flushSize);
        this.flushInterval = Duration.ofMillis(Math.max(1, flushIntervalMillis));
        this.flusherExecutor = Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "standard-kline-batch-flusher");
            thread.setDaemon(true);
            return thread;
        });
    }

    @PostConstruct
    public void start() {
        if (running.compareAndSet(false, true)) {
            flusherExecutor.submit(this::drainLoop);
        }
    }

    @Override
    public void enqueue(StandardKLine kLine) {
        if (!running.get()) {
            throw new IllegalStateException("BatchKLineRepository is not running");
        }

        try {
            boolean offered = queue.offer(kLine, OFFER_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (!offered) {
                throw new IllegalStateException("standard_kline_data buffer is full");
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while enqueueing standard kline data", ex);
        }
    }

    @PreDestroy
    public void stop() {
        if (running.compareAndSet(true, false)) {
            flusherExecutor.shutdownNow();
            flushRemaining();
        }
    }

    private void drainLoop() {
        while (running.get() || !queue.isEmpty()) {
            try {
                List<StandardKLine> batch = takeBatch();
                if (!batch.isEmpty()) {
                    flush(batch);
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                break;
            } catch (RuntimeException ex) {
                log.error("Failed to flush standard kline batch, pendingQueueSize={}", queue.size(), ex);
            }
        }
    }

    private List<StandardKLine> takeBatch() throws InterruptedException {
        List<StandardKLine> batch = new ArrayList<>(flushSize);
        StandardKLine first = queue.poll(flushInterval.toMillis(), TimeUnit.MILLISECONDS);
        if (first == null) {
            return batch;
        }
        batch.add(first);

        long deadlineNanos = System.nanoTime() + flushInterval.toNanos();
        while (batch.size() < flushSize) {
            long waitNanos = deadlineNanos - System.nanoTime();
            if (waitNanos <= 0) {
                break;
            }
            StandardKLine next = queue.poll(waitNanos, TimeUnit.NANOSECONDS);
            if (next == null) {
                break;
            }
            batch.add(next);
        }
        queue.drainTo(batch, flushSize - batch.size());
        return batch;
    }

    private void flushRemaining() {
        List<StandardKLine> batch = new ArrayList<>(flushSize);
        queue.drainTo(batch);
        if (!batch.isEmpty()) {
            flush(batch);
        }
    }

    private void flush(List<StandardKLine> batch) {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(UPSERT_SQL)) {
            connection.setAutoCommit(false);
            for (StandardKLine kLine : batch) {
                bind(statement, kLine);
                statement.addBatch();
            }
            statement.executeBatch();
            connection.commit();
            log.info("Flushed standard kline batch, rows={}", batch.size());
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed to execute standard kline batch upsert", ex);
        }
    }

    private void bind(PreparedStatement statement, StandardKLine kLine) throws SQLException {
        statement.setString(1, kLine.stockCode().value());
        statement.setString(2, kLine.stockName());
        statement.setObject(3, kLine.tradeDate());
        statement.setString(4, kLine.interval().name());
        statement.setBigDecimal(5, kLine.openPrice());
        statement.setBigDecimal(6, kLine.closePrice());
        statement.setBigDecimal(7, kLine.highPrice());
        statement.setBigDecimal(8, kLine.lowPrice());
        statement.setBigDecimal(9, kLine.volume());
        statement.setBigDecimal(10, kLine.turnoverAmount());
        statement.setBigDecimal(11, kLine.turnoverRate());
        statement.setString(12, kLine.source());
        statement.setTimestamp(13, Timestamp.valueOf(kLine.receivedAt()));
    }
}
