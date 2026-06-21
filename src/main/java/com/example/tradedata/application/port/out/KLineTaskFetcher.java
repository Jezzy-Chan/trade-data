package com.example.tradedata.application.port.out;

import com.example.tradedata.domain.model.MarketDataTask;
import com.example.tradedata.domain.model.StandardKLine;
import java.util.List;
import reactor.core.publisher.Mono;

@FunctionalInterface
public interface KLineTaskFetcher {

    Mono<List<StandardKLine>> fetch(MarketDataTask task);
}
