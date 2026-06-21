package com.example.tradedata.application.port.out;

import com.example.tradedata.domain.model.DailyMarketData;
import com.example.tradedata.domain.model.StockCode;
import java.util.Optional;

public interface RealtimeMarketDataPort {

    Optional<DailyMarketData> fetchFinalDailyData(StockCode stockCode);
}
