package com.example.tradedata.infrastructure.marketdata.provider;

import com.example.tradedata.domain.model.DailyMarketData;
import com.example.tradedata.domain.model.StockCode;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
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
@Order(10)
@ConditionalOnProperty(prefix = "market.data-source.eastmoney", name = "enabled", havingValue = "true", matchIfMissing = true)
public class EastmoneyHistoricalMarketDataProvider extends MarketDataProviderSupport
        implements HistoricalMarketDataProvider {

    private static final Logger log = LoggerFactory.getLogger(EastmoneyHistoricalMarketDataProvider.class);
    private static final String KLINE_URL = "https://push2his.eastmoney.com/api/qt/stock/kline/get";

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;

    public EastmoneyHistoricalMarketDataProvider(HttpClient marketDataHttpClient, ObjectMapper objectMapper) {
        this.httpClient = marketDataHttpClient;
        this.objectMapper = objectMapper;
    }

    @Override
    public String sourceName() {
        return "eastmoney";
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
                log.error("Eastmoney kline request returned non-2xx status, stockCode={}, status={}",
                        stockCode.value(), response.statusCode());
                return Optional.empty();
            }

            return Optional.of(parseResponse(stockCode, response.body()));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            log.error("Eastmoney kline request interrupted, stockCode={}", stockCode.value(), ex);
            return Optional.empty();
        } catch (IOException | RuntimeException ex) {
            log.error("Eastmoney kline request or parse failed, stockCode={}, reason={}",
                    stockCode.value(), ex.getMessage());
            return Optional.empty();
        }
    }

    private HttpRequest buildRequest(StockCode stockCode, LocalDate startDate, LocalDate endDate) {
        String query = "secid=" + encode(toEastmoneySecId(stockCode))
                + "&fields1=f1,f2,f3,f4,f5,f6"
                + "&fields2=f51,f52,f53,f54,f55,f56,f57,f58,f59,f60,f61"
                + "&klt=101"
                + "&fqt=0"
                + "&beg=" + formatDate(startDate)
                + "&end=" + formatDate(endDate);

        return baseRequest(URI.create(KLINE_URL + "?" + query))
                .header("Referer", "https://quote.eastmoney.com/")
                .build();
    }

    private List<DailyMarketData> parseResponse(StockCode requestedStockCode, String responseBody)
            throws IOException {
        if (responseBody == null || responseBody.isBlank()) {
            throw new IllegalArgumentException("Eastmoney response body is blank");
        }

        JsonNode root = objectMapper.readTree(responseBody);
        int responseCode = root.path("rc").asInt(-1);
        if (responseCode != 0) {
            throw new IllegalArgumentException("Eastmoney response rc is " + responseCode);
        }

        JsonNode data = root.path("data");
        if (data.isMissingNode() || data.isNull()) {
            return List.of();
        }

        StockCode stockCode = StockCode.of(data.path("code").asText(requestedStockCode.value()));
        String stockName = data.path("name").asText("");
        JsonNode klines = data.path("klines");
        if (!klines.isArray() || klines.isEmpty()) {
            return List.of();
        }

        List<DailyMarketData> result = new ArrayList<>(klines.size());
        for (JsonNode kline : klines) {
            result.add(parseKLine(stockCode, stockName, kline.asText()));
        }
        return result;
    }

    private DailyMarketData parseKLine(StockCode stockCode, String stockName, String kline) {
        String[] items = kline.split(",", -1);
        if (items.length < 7) {
            throw new IllegalArgumentException("Eastmoney kline field count is less than 7: " + kline);
        }

        BigDecimal amountInWan = parseRequiredDecimal(items[6], "amount")
                .divide(YUAN_PER_WAN, 2, RoundingMode.HALF_UP);

        return new DailyMarketData(
                stockCode,
                stockName,
                LocalDate.parse(items[0]),
                parseRequiredDecimal(items[2], "closePrice"),
                parseRequiredDecimal(items[3], "highPrice"),
                parseRequiredDecimal(items[4], "lowPrice"),
                amountInWan,
                items.length > 10 ? parseNullableDecimal(items[10]) : null
        );
    }
}
