package com.example.tradedata.infrastructure.marketdata;

import com.example.tradedata.application.port.out.HistoricalMarketDataPort;
import com.example.tradedata.domain.model.DailyMarketData;
import com.example.tradedata.domain.model.StockCode;
import com.example.tradedata.infrastructure.marketdata.provider.HistoricalMarketDataProvider;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.AnnotationAwareOrderComparator;
import org.springframework.stereotype.Component;

@Component
public class CompositeHistoricalMarketDataGateway implements HistoricalMarketDataPort {

    private static final Logger log = LoggerFactory.getLogger(CompositeHistoricalMarketDataGateway.class);

    private final List<HistoricalMarketDataProvider> providers;

    public CompositeHistoricalMarketDataGateway(List<HistoricalMarketDataProvider> providers) {
        this.providers = providers.stream()
                .sorted(AnnotationAwareOrderComparator.INSTANCE)
                .toList();
    }

    @Override
    public Optional<List<DailyMarketData>> fetchDailyKLines(
            StockCode stockCode,
            LocalDate startDate,
            LocalDate endDate
    ) {
        for (HistoricalMarketDataProvider provider : providers) {
            try {
                Optional<List<DailyMarketData>> result =
                        provider.fetchDailyKLines(stockCode, startDate, endDate);
                if (result.isPresent() && !result.get().isEmpty()) {
                    log.info("Fetched historical market data, source={}, stockCode={}, rows={}",
                            provider.sourceName(), stockCode.value(), result.get().size());
                    return result;
                }
                log.warn("Historical market data source returned empty, source={}, stockCode={}",
                        provider.sourceName(), stockCode.value());
            } catch (RuntimeException ex) {
                log.warn("Historical market data source failed, source={}, stockCode={}, reason={}",
                        provider.sourceName(), stockCode.value(), ex.getMessage());
            }
        }

        log.error("All historical market data sources failed, stockCode={}", stockCode.value());
        return Optional.empty();
    }
}
