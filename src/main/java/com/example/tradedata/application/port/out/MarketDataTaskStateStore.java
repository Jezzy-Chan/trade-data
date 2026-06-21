package com.example.tradedata.application.port.out;

import com.example.tradedata.domain.model.KLineInterval;
import com.example.tradedata.domain.model.MarketDataTask;
import com.example.tradedata.domain.model.StockCode;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface MarketDataTaskStateStore {

    void ensureTasks(Collection<MarketDataTask> tasks);

    List<MarketDataTask> loadRunnableTasks(int limit);

    boolean markRunning(StockCode stockCode, LocalDate tradeDate, KLineInterval interval);

    void markSuccess(StockCode stockCode, LocalDate tradeDate, KLineInterval interval);

    void markFailed(StockCode stockCode, LocalDate tradeDate, KLineInterval interval, String reason);

    Optional<MarketDataTask> find(StockCode stockCode, LocalDate tradeDate, KLineInterval interval);
}
