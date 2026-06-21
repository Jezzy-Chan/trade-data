package com.example.tradedata.interfaces.runner;

import com.example.tradedata.application.service.StockMarketSyncService;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(prefix = "market.realtime-sync", name = "enabled", havingValue = "true")
public class StockMarketSyncRunner implements ApplicationRunner {

    private final StockMarketSyncService stockMarketSyncService;

    public StockMarketSyncRunner(StockMarketSyncService stockMarketSyncService) {
        this.stockMarketSyncService = stockMarketSyncService;
    }

    @Override
    public void run(ApplicationArguments args) {
        String stockCode = args.getOptionValues("market.realtime-sync.stock-code") == null
                ? "600519"
                : args.getOptionValues("market.realtime-sync.stock-code").get(0);
        stockMarketSyncService.syncDailyData(stockCode);
    }
}
