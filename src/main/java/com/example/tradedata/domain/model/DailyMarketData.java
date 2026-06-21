package com.example.tradedata.domain.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

public record DailyMarketData(
        StockCode stockCode,
        String stockName,
        LocalDate tradeDate,
        BigDecimal closePrice,
        BigDecimal highPrice,
        BigDecimal lowPrice,
        BigDecimal turnoverVolume,
        BigDecimal turnoverRate
) {

    public DailyMarketData {
        Objects.requireNonNull(stockCode, "stockCode must not be null");
        stockName = stockName == null ? "" : stockName.trim();
        Objects.requireNonNull(tradeDate, "tradeDate must not be null");
        Objects.requireNonNull(closePrice, "closePrice must not be null");
        Objects.requireNonNull(highPrice, "highPrice must not be null");
        Objects.requireNonNull(lowPrice, "lowPrice must not be null");
    }
}
