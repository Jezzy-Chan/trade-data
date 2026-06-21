package com.example.tradedata.application.service;

import com.example.tradedata.application.port.out.DailyMarketDataRepositoryPort;
import com.example.tradedata.application.port.out.RealtimeMarketDataPort;
import com.example.tradedata.domain.model.DailyMarketData;
import com.example.tradedata.domain.model.StockCode;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class StockMarketSyncService {

    private static final Logger log = LoggerFactory.getLogger(StockMarketSyncService.class);

    private final RealtimeMarketDataPort realtimeMarketDataPort;
    private final DailyMarketDataRepositoryPort repositoryPort;

    public StockMarketSyncService(
            RealtimeMarketDataPort realtimeMarketDataPort,
            DailyMarketDataRepositoryPort repositoryPort
    ) {
        this.realtimeMarketDataPort = realtimeMarketDataPort;
        this.repositoryPort = repositoryPort;
    }

    public void syncDailyData(String rawCode) {
        StockCode stockCode = StockCode.of(rawCode);
        Optional<DailyMarketData> optionalDailyData = realtimeMarketDataPort.fetchFinalDailyData(stockCode);
        if (optionalDailyData.isEmpty()) {
            return;
        }

        DailyMarketData dailyData = optionalDailyData.get();
        repositoryPort.upsert(dailyData);
        log.info("Synced daily market data, stockCode={}, tradeDate={}",
                dailyData.stockCode().value(), dailyData.tradeDate());
    }
}
