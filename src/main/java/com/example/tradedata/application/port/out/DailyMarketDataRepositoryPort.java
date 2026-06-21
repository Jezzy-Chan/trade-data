package com.example.tradedata.application.port.out;

import com.example.tradedata.domain.model.BackfillTargetCriteria;
import com.example.tradedata.domain.model.DailyMarketData;
import com.example.tradedata.domain.model.StockCode;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface DailyMarketDataRepositoryPort {

    Optional<DailyMarketData> findByStockCodeAndTradeDate(StockCode stockCode, LocalDate tradeDate);

    List<StockCode> findBackfillTargets(BackfillTargetCriteria criteria);

    Set<LocalDate> findExistingTradeDates(StockCode stockCode, LocalDate startDate, LocalDate endDate);

    int upsertAll(List<DailyMarketData> stockDataList);

    void upsert(DailyMarketData dailyMarketData);
}
