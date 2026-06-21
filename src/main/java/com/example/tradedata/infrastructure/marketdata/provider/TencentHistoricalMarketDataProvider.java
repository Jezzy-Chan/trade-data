package com.example.tradedata.infrastructure.marketdata.provider;

import com.example.tradedata.domain.model.DailyMarketData;
import com.example.tradedata.domain.model.StockCode;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Component
@Order(20)
@ConditionalOnProperty(prefix = "market.data-source.tencent", name = "enabled", havingValue = "true", matchIfMissing = true)
public class TencentHistoricalMarketDataProvider extends MarketDataProviderSupport
        implements HistoricalMarketDataProvider {

    private static final Logger log = LoggerFactory.getLogger(TencentHistoricalMarketDataProvider.class);
    private static final String KLINE_URL = "https://web.ifzq.gtimg.cn/appstock/app/kline/kline";

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;

    public TencentHistoricalMarketDataProvider(HttpClient marketDataHttpClient, ObjectMapper objectMapper) {
        this.httpClient = marketDataHttpClient;
        this.objectMapper = objectMapper;
    }

    @Override
    public String sourceName() {
        return "tencent";
    }

    @Override
    public Optional<List<DailyMarketData>> fetchDailyKLines(
            StockCode stockCode,
            LocalDate startDate,
            LocalDate endDate
    ) {
        try {
            HttpResponse<String> response = httpClient.send(
                    buildRequest(stockCode, startDate, endDate),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
            );
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                log.error("Tencent kline request returned non-2xx status, stockCode={}, status={}",
                        stockCode.value(), response.statusCode());
                return Optional.empty();
            }
            return Optional.of(parseResponse(stockCode, response.body()));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            log.error("Tencent kline request interrupted, stockCode={}", stockCode.value(), ex);
            return Optional.empty();
        } catch (IOException | RuntimeException ex) {
            log.error("Tencent kline request or parse failed, stockCode={}, reason={}",
                    stockCode.value(), ex.getMessage());
            return Optional.empty();
        }
    }

    private HttpRequest buildRequest(StockCode stockCode, LocalDate startDate, LocalDate endDate) {
        String query = "param=" + encode(toMarketPrefixedCode(stockCode))
                + ",day,"
                + startDate
                + ","
                + endDate
                + ",640";

        return baseRequest(URI.create(KLINE_URL + "?" + query))
                .header("Referer", "https://gu.qq.com/")
                .build();
    }

    private List<DailyMarketData> parseResponse(StockCode requestedStockCode, String responseBody)
            throws IOException {
        if (responseBody == null || responseBody.isBlank()) {
            throw new IllegalArgumentException("Tencent response body is blank");
        }

        String marketCode = toMarketPrefixedCode(requestedStockCode);
        JsonNode root = objectMapper.readTree(responseBody);
        int responseCode = root.path("code").asInt(-1);
        if (responseCode != 0) {
            throw new IllegalArgumentException("Tencent response code is " + responseCode);
        }

        JsonNode stockNode = root.path("data").path(marketCode);
        if (stockNode.isMissingNode() || stockNode.isNull()) {
            return List.of();
        }

        String stockName = stockNode.path("qt").path(marketCode).path(1).asText("");
        JsonNode klines = stockNode.path("day");
        if (!klines.isArray() || klines.isEmpty()) {
            return List.of();
        }

        List<DailyMarketData> result = new ArrayList<>(klines.size());
        for (JsonNode kline : klines) {
            result.add(parseKLine(requestedStockCode, stockName, kline));
        }
        return result;
    }

    private DailyMarketData parseKLine(StockCode stockCode, String stockName, JsonNode kline) {
        if (!kline.isArray() || kline.size() < 5) {
            throw new IllegalArgumentException("Tencent kline field count is less than 5: " + kline);
        }

        return new DailyMarketData(
                stockCode,
                stockName,
                LocalDate.parse(kline.path(0).asText()),
                parseRequiredDecimal(kline.path(2).asText(), "closePrice"),
                parseRequiredDecimal(kline.path(3).asText(), "highPrice"),
                parseRequiredDecimal(kline.path(4).asText(), "lowPrice"),
                null,
                null
        );
    }
}
