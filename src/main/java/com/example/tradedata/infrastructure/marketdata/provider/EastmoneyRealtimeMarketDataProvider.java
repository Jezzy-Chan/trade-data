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
@Order(30)
@ConditionalOnProperty(prefix = "market.data-source.eastmoney", name = "enabled", havingValue = "true", matchIfMissing = true)
public class EastmoneyRealtimeMarketDataProvider extends MarketDataProviderSupport
        implements RealtimeMarketDataProvider {

    private static final Logger log = LoggerFactory.getLogger(EastmoneyRealtimeMarketDataProvider.class);
    private static final String QUOTE_URL = "https://push2.eastmoney.com/api/qt/stock/get";
    private static final DateTimeFormatter TRADE_DATE_FORMATTER = DateTimeFormatter.BASIC_ISO_DATE;

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;

    public EastmoneyRealtimeMarketDataProvider(HttpClient marketDataHttpClient, ObjectMapper objectMapper) {
        this.httpClient = marketDataHttpClient;
        this.objectMapper = objectMapper;
    }

    @Override
    public String sourceName() {
        return "eastmoney";
    }

    @Override
    public Optional<DailyMarketData> fetchFinalDailyData(StockCode stockCode) {
        try {
            HttpResponse<String> response = httpClient.send(
                    buildRequest(stockCode),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
            );
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                log.error("Eastmoney quote request returned non-2xx status, stockCode={}, status={}",
                        stockCode.value(), response.statusCode());
                return Optional.empty();
            }
            return Optional.of(parseResponse(stockCode, response.body()));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            log.error("Eastmoney quote request interrupted, stockCode={}", stockCode.value(), ex);
            return Optional.empty();
        } catch (IOException | RuntimeException ex) {
            log.error("Eastmoney quote request or parse failed, stockCode={}, reason={}",
                    stockCode.value(), ex.getMessage());
            return Optional.empty();
        }
    }

    private HttpRequest buildRequest(StockCode stockCode) {
        String query = "secid=" + encode(toEastmoneySecId(stockCode))
                + "&fields=f43,f44,f45,f48,f57,f58,f86,f168";

        return HttpRequest.newBuilder(URI.create(QUOTE_URL + "?" + query))
                .timeout(REALTIME_REQUEST_TIMEOUT)
                .header("Referer", "https://quote.eastmoney.com/")
                .header("User-Agent", BROWSER_USER_AGENT)
                .GET()
                .build();
    }

    private DailyMarketData parseResponse(StockCode requestedStockCode, String responseBody)
            throws IOException {
        if (responseBody == null || responseBody.isBlank()) {
            throw new IllegalArgumentException("Eastmoney quote response body is blank");
        }

        JsonNode root = objectMapper.readTree(responseBody);
        int responseCode = root.path("rc").asInt(-1);
        if (responseCode != 0) {
            throw new IllegalArgumentException("Eastmoney quote response rc is " + responseCode);
        }

        JsonNode data = root.path("data");
        if (data.isMissingNode() || data.isNull()) {
            throw new IllegalArgumentException("Eastmoney quote response data is empty");
        }

        StockCode stockCode = StockCode.of(data.path("f57").asText(requestedStockCode.value()));
        return new DailyMarketData(
                stockCode,
                data.path("f58").asText(""),
                parseTradeDate(data.path("f86").asText("")),
                parseRequiredScaledDecimal(data.path("f43").asText(), 2, "closePrice"),
                parseRequiredScaledDecimal(data.path("f44").asText(), 2, "highPrice"),
                parseRequiredScaledDecimal(data.path("f45").asText(), 2, "lowPrice"),
                yuanToWan(parseNullableDecimal(data.path("f48").asText())),
                parseNullableScaledDecimal(data.path("f168").asText(), 2)
        );
    }

    private LocalDate parseTradeDate(String rawValue) {
        if (rawValue != null && rawValue.length() >= 8) {
            return LocalDate.parse(rawValue.substring(0, 8), TRADE_DATE_FORMATTER);
        }
        return LocalDate.now();
    }
}
