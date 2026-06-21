package com.example.tradedata.infrastructure.marketdata;

import com.example.tradedata.application.port.out.RealtimeMarketDataPort;
import com.example.tradedata.domain.model.DailyMarketData;
import com.example.tradedata.domain.model.StockCode;
import com.example.tradedata.infrastructure.marketdata.provider.RealtimeMarketDataProvider;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.AnnotationAwareOrderComparator;
import org.springframework.stereotype.Component;

@Component
public class CompositeRealtimeMarketDataGateway implements RealtimeMarketDataPort {

    private static final Logger log = LoggerFactory.getLogger(CompositeRealtimeMarketDataGateway.class);

    private final List<RealtimeMarketDataProvider> providers;

    public CompositeRealtimeMarketDataGateway(List<RealtimeMarketDataProvider> providers) {
        this.providers = providers.stream()
                .sorted(AnnotationAwareOrderComparator.INSTANCE)
                .toList();
    }

    @Override
    public Optional<DailyMarketData> fetchFinalDailyData(StockCode stockCode) {
        for (RealtimeMarketDataProvider provider : providers) {
            try {
                Optional<DailyMarketData> result = provider.fetchFinalDailyData(stockCode);
                if (result.isPresent()) {
                    DailyMarketData dailyData = result.get();
                    log.info("Fetched realtime market data, source={}, stockCode={}, tradeDate={}",
                            provider.sourceName(), dailyData.stockCode().value(), dailyData.tradeDate());
                    return result;
                }
                log.warn("Realtime market data source returned empty, source={}, stockCode={}",
                        provider.sourceName(), stockCode.value());
            } catch (RuntimeException ex) {
                log.warn("Realtime market data source failed, source={}, stockCode={}, reason={}",
                        provider.sourceName(), stockCode.value(), ex.getMessage());
            }
        }

        log.error("All realtime market data sources failed, stockCode={}", stockCode.value());
        return Optional.empty();
    }
}
