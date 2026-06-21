package com.example.tradedata.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.tradedata.application.port.out.DailyMarketDataRepositoryPort;
import com.example.tradedata.application.port.out.HistoricalMarketDataPort;
import com.example.tradedata.domain.model.BackfillTargetCriteria;
import com.example.tradedata.domain.model.DailyMarketData;
import com.example.tradedata.domain.model.HistoricalBackfillResult;
import com.example.tradedata.domain.model.StockCode;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class HistoricalMarketDataBackfillServiceTest {

    @Test
    void shouldSaveOnlyMissingTradeDatesWhenOnlyMissingEnabled() {
        StockCode stockCode = StockCode.of("600519");
        LocalDate existingDate = LocalDate.of(2026, 1, 2);
        LocalDate missingDate = LocalDate.of(2026, 1, 5);
        FakeRepositoryPort repositoryPort = new FakeRepositoryPort(List.of(stockCode), Set.of(existingDate));
        HistoricalMarketDataPort historicalPort = (code, startDate, endDate) -> Optional.of(List.of(
                marketData(stockCode, existingDate),
                marketData(stockCode, missingDate)
        ));
        HistoricalMarketDataBackfillService service =
                new HistoricalMarketDataBackfillService(repositoryPort, historicalPort);

        HistoricalBackfillResult result = service.backfillExistingStocks(
                criteria(true),
                0,
                1,
                0,
                0,
                5
        );

        assertThat(result.savedRowCount()).isEqualTo(1);
        assertThat(repositoryPort.savedData)
                .extracting(DailyMarketData::tradeDate)
                .containsExactly(missingDate);
    }

    @Test
    void shouldOverwriteFetchedRowsWhenOnlyMissingDisabled() {
        StockCode stockCode = StockCode.of("600519");
        LocalDate existingDate = LocalDate.of(2026, 1, 2);
        LocalDate missingDate = LocalDate.of(2026, 1, 5);
        FakeRepositoryPort repositoryPort = new FakeRepositoryPort(List.of(stockCode), Set.of(existingDate));
        HistoricalMarketDataPort historicalPort = (code, startDate, endDate) -> Optional.of(List.of(
                marketData(stockCode, existingDate),
                marketData(stockCode, missingDate)
        ));
        HistoricalMarketDataBackfillService service =
                new HistoricalMarketDataBackfillService(repositoryPort, historicalPort);

        HistoricalBackfillResult result = service.backfillExistingStocks(
                criteria(false),
                0,
                1,
                0,
                0,
                5
        );

        assertThat(result.savedRowCount()).isEqualTo(2);
        assertThat(repositoryPort.savedData)
                .extracting(DailyMarketData::tradeDate)
                .containsExactly(existingDate, missingDate);
    }

    private static BackfillTargetCriteria criteria(boolean onlyMissing) {
        return new BackfillTargetCriteria(
                LocalDate.of(2026, 1, 1),
                LocalDate.of(2026, 1, 31),
                null,
                onlyMissing
        );
    }

    private static DailyMarketData marketData(StockCode stockCode, LocalDate tradeDate) {
        return new DailyMarketData(
                stockCode,
                "贵州茅台",
                tradeDate,
                decimal("1500.00"),
                decimal("1510.00"),
                decimal("1490.00"),
                decimal("100000.00"),
                decimal("0.5000")
        );
    }

    private static BigDecimal decimal(String value) {
        return new BigDecimal(value);
    }

    private static final class FakeRepositoryPort implements DailyMarketDataRepositoryPort {

        private final List<StockCode> targets;
        private final Set<LocalDate> existingTradeDates;
        private final List<DailyMarketData> savedData = new ArrayList<>();

        private FakeRepositoryPort(List<StockCode> targets, Set<LocalDate> existingTradeDates) {
            this.targets = targets;
            this.existingTradeDates = existingTradeDates;
        }

        @Override
        public Optional<DailyMarketData> findByStockCodeAndTradeDate(StockCode stockCode, LocalDate tradeDate) {
            return Optional.empty();
        }

        @Override
        public List<StockCode> findBackfillTargets(BackfillTargetCriteria criteria) {
            return targets;
        }

        @Override
        public Set<LocalDate> findExistingTradeDates(StockCode stockCode, LocalDate startDate, LocalDate endDate) {
            return existingTradeDates;
        }

        @Override
        public int upsertAll(List<DailyMarketData> stockDataList) {
            savedData.addAll(stockDataList);
            return stockDataList.size();
        }

        @Override
        public void upsert(DailyMarketData dailyMarketData) {
            savedData.add(dailyMarketData);
        }
    }
}
