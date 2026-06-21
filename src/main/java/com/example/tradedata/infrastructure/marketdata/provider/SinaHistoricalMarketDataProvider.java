package com.example.tradedata.infrastructure.marketdata.provider;

import com.example.tradedata.domain.model.DailyMarketData;
import com.example.tradedata.domain.model.StockCode;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Component
@Order(30)
@ConditionalOnProperty(prefix = "market.data-source.sina", name = "enabled", havingValue = "true", matchIfMissing = true)
public class SinaHistoricalMarketDataProvider extends MarketDataProviderSupport
        implements HistoricalMarketDataProvider {

    private static final Logger log = LoggerFactory.getLogger(SinaHistoricalMarketDataProvider.class);
    private static final String KLINE_URL =
            "https://money.finance.sina.com.cn/quotes_service/api/json_v2.php/CN_MarketData.getKLineData";

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;

    public SinaHistoricalMarketDataProvider(HttpClient marketDataHttpClient, ObjectMapper objectMapper) {
        this.httpClient = marketDataHttpClient;
        this.objectMapper = objectMapper.copy()
                .configure(JsonParser.Feature.ALLOW_UNQUOTED_FIELD_NAMES, true)
                .configure(JsonParser.Feature.ALLOW_SINGLE_QUOTES, true);
    }

    @Override
    public String sourceName() {
        return "sina";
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
                log.error("Sina kline request returned non-2xx status, stockCode={}, status={}",
                        stockCode.value(), response.statusCode());
                return Optional.empty();
            }
            return Optional.of(parseResponse(stockCode, startDate, endDate, response.body()));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            log.error("Sina kline request interrupted, stockCode={}", stockCode.value(), ex);
            return Optional.empty();
        } catch (IOException | RuntimeException ex) {
            log.error("Sina kline request or parse failed, stockCode={}, reason={}",
                    stockCode.value(), ex.getMessage());
            return Optional.empty();
        }
    }

    private HttpRequest buildRequest(StockCode stockCode, LocalDate startDate, LocalDate endDate) {
        String query = "symbol=" + encode(toMarketPrefixedCode(stockCode))
                + "&scale=240"
                + "&ma=no"
                + "&datalen=" + estimateDataLength(startDate, endDate);

        return baseRequest(URI.create(KLINE_URL + "?" + query))
                .header("Referer", "https://finance.sina.com.cn/")
                .build();
    }

    private int estimateDataLength(LocalDate startDate, LocalDate endDate) {
        long days = ChronoUnit.DAYS.between(startDate, endDate) + 30;
        return Math.toIntExact(Math.max(1, Math.min(1023, days)));
    }

    private List<DailyMarketData> parseResponse(
            StockCode stockCode,
            LocalDate startDate,
            LocalDate endDate,
            String responseBody
    ) throws IOException {
        if (responseBody == null || responseBody.isBlank() || "null".equalsIgnoreCase(responseBody.trim())) {
            return List.of();
        }

        JsonNode root = objectMapper.readTree(responseBody);
        if (!root.isArray() || root.isEmpty()) {
            return List.of();
        }

        List<DailyMarketData> result = new ArrayList<>(root.size());
        for (JsonNode node : root) {
            DailyMarketData dailyData = parseKLine(stockCode, node);
            if (!dailyData.tradeDate().isBefore(startDate) && !dailyData.tradeDate().isAfter(endDate)) {
                result.add(dailyData);
            }
        }
        return result;
    }

    private DailyMarketData parseKLine(StockCode stockCode, JsonNode node) {
        LocalDate tradeDate = LocalDate.parse(node.path("day").asText().substring(0, 10));
        return new DailyMarketData(
                stockCode,
                "",
                tradeDate,
                parseRequiredDecimal(node.path("close").asText(), "closePrice"),
                parseRequiredDecimal(node.path("high").asText(), "highPrice"),
                parseRequiredDecimal(node.path("low").asText(), "lowPrice"),
                null,
                null
        );
    }
}
