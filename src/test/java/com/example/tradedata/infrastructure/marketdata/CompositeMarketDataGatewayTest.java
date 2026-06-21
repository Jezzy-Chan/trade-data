package com.example.tradedata.infrastructure.marketdata;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.tradedata.domain.model.DailyMarketData;
import com.example.tradedata.domain.model.StockCode;
import com.example.tradedata.infrastructure.marketdata.provider.HistoricalMarketDataProvider;
import com.example.tradedata.infrastructure.marketdata.provider.RealtimeMarketDataProvider;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class CompositeMarketDataGatewayTest {

    @Test
    void historicalGatewayShouldFallbackToNextSourceWhenFirstSourceReturnsEmpty() {
        DailyMarketData dailyData = marketData(LocalDate.of(2026, 6, 18));
        CompositeHistoricalMarketDataGateway gateway = new CompositeHistoricalMarketDataGateway(List.of(
                new EmptyHistoricalProvider("empty"),
                new FixedHistoricalProvider("fixed", List.of(dailyData))
        ));

        Optional<List<DailyMarketData>> result = gateway.fetchDailyKLines(
                StockCode.of("600519"),
                LocalDate.of(2026, 1, 1),
                LocalDate.of(2026, 6, 20)
        );

        assertThat(result).isPresent();
        assertThat(result.get()).containsExactly(dailyData);
    }

    @Test
    void realtimeGatewayShouldFallbackToNextSourceWhenFirstSourceFails() {
        DailyMarketData dailyData = marketData(LocalDate.of(2026, 6, 18));
        CompositeRealtimeMarketDataGateway gateway = new CompositeRealtimeMarketDataGateway(List.of(
                new FailingRealtimeProvider("failing"),
                new FixedRealtimeProvider("fixed", dailyData)
        ));

        Optional<DailyMarketData> result = gateway.fetchFinalDailyData(StockCode.of("600519"));

        assertThat(result).contains(dailyData);
    }

    @Test
    void realtimeGatewayShouldReturnEmptyWhenAllSourcesFail() {
        CompositeRealtimeMarketDataGateway gateway = new CompositeRealtimeMarketDataGateway(List.of(
                new FailingRealtimeProvider("one"),
                new EmptyRealtimeProvider("two")
        ));

        Optional<DailyMarketData> result = gateway.fetchFinalDailyData(StockCode.of("600519"));

        assertThat(result).isEmpty();
    }

    private static DailyMarketData marketData(LocalDate tradeDate) {
        return new DailyMarketData(
                StockCode.of("600519"),
                "Kweichow Moutai",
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

    private record EmptyHistoricalProvider(String sourceName) implements HistoricalMarketDataProvider {

        @Override
        public Optional<List<DailyMarketData>> fetchDailyKLines(
                StockCode stockCode,
                LocalDate startDate,
                LocalDate endDate
        ) {
            return Optional.empty();
        }
    }

    private record FixedHistoricalProvider(
            String sourceName,
            List<DailyMarketData> dailyData
    ) implements HistoricalMarketDataProvider {

        @Override
        public Optional<List<DailyMarketData>> fetchDailyKLines(
                StockCode stockCode,
                LocalDate startDate,
                LocalDate endDate
        ) {
            return Optional.of(dailyData);
        }
    }

    private record EmptyRealtimeProvider(String sourceName) implements RealtimeMarketDataProvider {

        @Override
        public Optional<DailyMarketData> fetchFinalDailyData(StockCode stockCode) {
            return Optional.empty();
        }
    }

    private record FailingRealtimeProvider(String sourceName) implements RealtimeMarketDataProvider {

        @Override
        public Optional<DailyMarketData> fetchFinalDailyData(StockCode stockCode) {
            throw new IllegalStateException("boom");
        }
    }

    private record FixedRealtimeProvider(
            String sourceName,
            DailyMarketData dailyData
    ) implements RealtimeMarketDataProvider {

        @Override
        public Optional<DailyMarketData> fetchFinalDailyData(StockCode stockCode) {
            return Optional.of(dailyData);
        }
    }
}
