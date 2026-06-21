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
import java.time.format.DateTimeFormatter;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Component
@Order(40)
@ConditionalOnProperty(prefix = "market.data-source.netease", name = "enabled", havingValue = "true", matchIfMissing = true)
public class NeteaseRealtimeMarketDataProvider extends MarketDataProviderSupport
        implements RealtimeMarketDataProvider {

    private static final Logger log = LoggerFactory.getLogger(NeteaseRealtimeMarketDataProvider.class);
    private static final String FEED_URL = "http://api.money.126.net/data/feed/";
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm:ss");

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;

    public NeteaseRealtimeMarketDataProvider(HttpClient marketDataHttpClient, ObjectMapper objectMapper) {
        this.httpClient = marketDataHttpClient;
        this.objectMapper = objectMapper;
    }

    @Override
    public String sourceName() {
        return "netease";
    }

    @Override
    public Optional<DailyMarketData> fetchFinalDailyData(StockCode stockCode) {
        try {
            HttpResponse<String> response = httpClient.send(
                    buildRequest(stockCode),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
            );
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                log.error("Netease realtime request returned non-2xx status, stockCode={}, status={}",
                        stockCode.value(), response.statusCode());
                return Optional.empty();
            }
            return Optional.of(parseResponse(stockCode, response.body()));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            log.error("Netease realtime request interrupted, stockCode={}", stockCode.value(), ex);
            return Optional.empty();
        } catch (IOException | RuntimeException ex) {
            log.error("Netease realtime request or parse failed, stockCode={}, reason={}",
                    stockCode.value(), ex.getMessage());
            return Optional.empty();
        }
    }

    private HttpRequest buildRequest(StockCode stockCode) {
        String url = FEED_URL + encode(toNeteaseCode(stockCode)) + ",money.api";
        return HttpRequest.newBuilder(URI.create(url))
                .timeout(REALTIME_REQUEST_TIMEOUT)
                .header("Referer", "http://quotes.money.163.com/")
                .header("User-Agent", BROWSER_USER_AGENT)
                .GET()
                .build();
    }

    private DailyMarketData parseResponse(StockCode requestedStockCode, String responseBody)
            throws IOException {
        if (responseBody == null || responseBody.isBlank()) {
            throw new IllegalArgumentException("Netease realtime response body is blank");
        }

        String json = unwrapCallback(responseBody);
        JsonNode root = objectMapper.readTree(json);
        JsonNode data = root.path(toNeteaseCode(requestedStockCode));
        if (data.isMissingNode() || data.isNull()) {
            throw new IllegalArgumentException("Netease realtime response data is empty");
        }

        return new DailyMarketData(
                requestedStockCode,
                data.path("name").asText(""),
                parseTradeDate(data.path("time").asText("")),
                parseRequiredDecimal(data.path("price").asText(), "closePrice"),
                parseRequiredDecimal(data.path("high").asText(), "highPrice"),
                parseRequiredDecimal(data.path("low").asText(), "lowPrice"),
                yuanToWan(parseNullableDecimal(data.path("turnover").asText())),
                null
        );
    }

    private String unwrapCallback(String responseBody) {
        int startIndex = responseBody.indexOf('(');
        int endIndex = responseBody.lastIndexOf(')');
        if (startIndex < 0 || endIndex <= startIndex) {
            return responseBody.trim();
        }
        return responseBody.substring(startIndex + 1, endIndex).trim();
    }

    private LocalDate parseTradeDate(String rawValue) {
        if (rawValue == null || rawValue.isBlank()) {
            return LocalDate.now();
        }
        return java.time.LocalDateTime.parse(rawValue.trim(), TIME_FORMATTER).toLocalDate();
    }
}
