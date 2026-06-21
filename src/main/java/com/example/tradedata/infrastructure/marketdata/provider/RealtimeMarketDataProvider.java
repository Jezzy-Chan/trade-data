package com.example.tradedata.infrastructure.marketdata.provider;

import com.example.tradedata.domain.model.DailyMarketData;
import com.example.tradedata.domain.model.StockCode;
import java.util.Optional;

public interface RealtimeMarketDataProvider {

    String sourceName();

    Optional<DailyMarketData> fetchFinalDailyData(StockCode stockCode);
}
