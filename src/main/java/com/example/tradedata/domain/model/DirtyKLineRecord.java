package com.example.tradedata.domain.model;

import java.time.LocalDateTime;
import java.util.Objects;

public record DirtyKLineRecord(
        String stockCode,
        String tradeDate,
        String source,
        String reason,
        String rawPayload,
        LocalDateTime receivedAt
) {

    public DirtyKLineRecord {
        stockCode = stockCode == null ? "" : stockCode.trim();
        tradeDate = tradeDate == null ? "" : tradeDate.trim();
        source = source == null ? "unknown" : source.trim();
        Objects.requireNonNull(reason, "reason must not be null");
        rawPayload = rawPayload == null ? "" : rawPayload;
        receivedAt = receivedAt == null ? LocalDateTime.now() : receivedAt;
    }
}
