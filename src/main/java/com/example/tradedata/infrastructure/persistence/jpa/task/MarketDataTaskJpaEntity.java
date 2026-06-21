package com.example.tradedata.infrastructure.persistence.jpa.task;

import com.example.tradedata.domain.model.KLineInterval;
import com.example.tradedata.domain.model.TaskStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

@Entity
@Table(
        name = "market_data_task",
        uniqueConstraints = {
                @UniqueConstraint(columnNames = {"stock_code", "trade_date", "kline_interval"})
        }
)
/*
 * DDL reference:
 *
 * CREATE TABLE market_data_task (
 *     id BIGSERIAL PRIMARY KEY,
 *     stock_code VARCHAR(20) NOT NULL,
 *     trade_date DATE NOT NULL,
 *     kline_interval VARCHAR(20) NOT NULL,
 *     status VARCHAR(20) NOT NULL,
 *     attempt_count INTEGER NOT NULL DEFAULT 0,
 *     last_error TEXT,
 *     created_at TIMESTAMP,
 *     updated_at TIMESTAMP
 * );
 *
 * CREATE UNIQUE INDEX uk_market_data_task_scope
 *     ON market_data_task (stock_code, trade_date, kline_interval);
 */
public class MarketDataTaskJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "stock_code", length = 20, nullable = false)
    private String stockCode;

    @Column(name = "trade_date", nullable = false)
    private LocalDate tradeDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "kline_interval", length = 20, nullable = false)
    private KLineInterval interval;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 20, nullable = false)
    private TaskStatus status;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    @Column(name = "last_error")
    private String lastError;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    protected MarketDataTaskJpaEntity() {
    }

    public MarketDataTaskJpaEntity(
            String stockCode,
            LocalDate tradeDate,
            KLineInterval interval,
            TaskStatus status
    ) {
        this.stockCode = stockCode;
        this.tradeDate = tradeDate;
        this.interval = interval;
        this.status = status;
        this.attemptCount = 0;
        this.lastError = "";
    }

    public String getStockCode() {
        return stockCode;
    }

    public LocalDate getTradeDate() {
        return tradeDate;
    }

    public KLineInterval getInterval() {
        return interval;
    }

    public TaskStatus getStatus() {
        return status;
    }

    public int getAttemptCount() {
        return attemptCount;
    }

    public String getLastError() {
        return lastError;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }
}
