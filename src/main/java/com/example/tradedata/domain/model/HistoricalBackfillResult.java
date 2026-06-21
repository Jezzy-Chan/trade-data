package com.example.tradedata.domain.model;

public record HistoricalBackfillResult(
        int totalStockCount,
        int targetStockCount,
        int succeededStockCount,
        int failedStockCount,
        int savedRowCount
) {
}
