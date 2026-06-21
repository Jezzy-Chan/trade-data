package com.example.tradedata.infrastructure.marketdata.provider;

import com.example.tradedata.domain.model.DailyMarketData;
import com.example.tradedata.domain.model.StockCode;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface HistoricalMarketDataProvider {

    String sourceName();

    Optional<List<DailyMarketData>> fetchDailyKLines(
            StockCode stockCode,
            LocalDate startDate,
            LocalDate endDate
    );
}
