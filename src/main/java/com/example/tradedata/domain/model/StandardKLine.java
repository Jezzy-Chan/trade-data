package com.example.tradedata.domain.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Objects;

public record StandardKLine(
        StockCode stockCode,
        String stockName,
        LocalDate tradeDate,
        KLineInterval interval,
        BigDecimal openPrice,
        BigDecimal closePrice,
        BigDecimal highPrice,
        BigDecimal lowPrice,
        BigDecimal volume,
        BigDecimal turnoverAmount,
        BigDecimal turnoverRate,
        String source,
        LocalDateTime receivedAt
) {

    public StandardKLine {
        Objects.requireNonNull(stockCode, "stockCode must not be null");
        stockName = stockName == null ? "" : stockName.trim();
        Objects.requireNonNull(tradeDate, "tradeDate must not be null");
        Objects.requireNonNull(interval, "interval must not be null");
        Objects.requireNonNull(openPrice, "openPrice must not be null");
        Objects.requireNonNull(closePrice, "closePrice must not be null");
        Objects.requireNonNull(highPrice, "highPrice must not be null");
        Objects.requireNonNull(lowPrice, "lowPrice must not be null");
        source = source == null ? "unknown" : source.trim();
        receivedAt = receivedAt == null ? LocalDateTime.now() : receivedAt;
    }

    public static StandardKLine fromDailyMarketData(DailyMarketData dailyData, String source) {
        BigDecimal openPrice = dailyData.closePrice();
        return new StandardKLine(
                dailyData.stockCode(),
                dailyData.stockName(),
                dailyData.tradeDate(),
                KLineInterval.DAY,
                openPrice,
                dailyData.closePrice(),
                dailyData.highPrice(),
                dailyData.lowPrice(),
                null,
                dailyData.turnoverVolume(),
                dailyData.turnoverRate(),
                source,
                LocalDateTime.now()
        );
    }
}
