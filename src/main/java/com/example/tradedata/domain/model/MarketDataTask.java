package com.example.tradedata.domain.model;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Objects;

public record MarketDataTask(
        StockCode stockCode,
        LocalDate tradeDate,
        KLineInterval interval,
        TaskStatus status,
        int attemptCount,
        String lastError,
        LocalDateTime updatedAt
) {

    public MarketDataTask {
        Objects.requireNonNull(stockCode, "stockCode must not be null");
        Objects.requireNonNull(tradeDate, "tradeDate must not be null");
        Objects.requireNonNull(interval, "interval must not be null");
        Objects.requireNonNull(status, "status must not be null");
        if (attemptCount < 0) {
            throw new IllegalArgumentException("attemptCount must not be negative");
        }
        lastError = lastError == null ? "" : lastError;
        updatedAt = updatedAt == null ? LocalDateTime.now() : updatedAt;
    }

    public static MarketDataTask pending(StockCode stockCode, LocalDate tradeDate, KLineInterval interval) {
        return new MarketDataTask(stockCode, tradeDate, interval, TaskStatus.PENDING, 0, "", LocalDateTime.now());
    }
}
