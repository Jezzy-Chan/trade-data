package com.example.tradedata.infrastructure.marketdata.provider;

import com.example.tradedata.domain.model.DailyMarketData;
import com.example.tradedata.domain.model.StockCode;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.Charset;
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
@Order(40)
@ConditionalOnProperty(prefix = "market.data-source.netease", name = "enabled", havingValue = "true", matchIfMissing = true)
public class NeteaseHistoricalMarketDataProvider extends MarketDataProviderSupport
        implements HistoricalMarketDataProvider {

    private static final Logger log = LoggerFactory.getLogger(NeteaseHistoricalMarketDataProvider.class);
    private static final String HISTORY_URL = "http://quotes.money.163.com/service/chddata.html";
    private static final Charset NETEASE_CHARSET = Charset.forName("GBK");
    private static final String FIELDS = "TCLOSE;HIGH;LOW;TURNOVER;VATURNOVER";

    private final HttpClient httpClient;

    public NeteaseHistoricalMarketDataProvider(HttpClient marketDataHttpClient) {
        this.httpClient = marketDataHttpClient;
    }

    @Override
    public String sourceName() {
        return "netease";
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
                    HttpResponse.BodyHandlers.ofString(NETEASE_CHARSET)
            );
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                log.error("Netease history request returned non-2xx status, stockCode={}, status={}",
                        stockCode.value(), response.statusCode());
                return Optional.empty();
            }
            return Optional.of(parseResponse(stockCode, response.body()));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            log.error("Netease history request interrupted, stockCode={}", stockCode.value(), ex);
            return Optional.empty();
        } catch (IOException | RuntimeException ex) {
            log.error("Netease history request or parse failed, stockCode={}, reason={}",
                    stockCode.value(), ex.getMessage());
            return Optional.empty();
        }
    }

    private HttpRequest buildRequest(StockCode stockCode, LocalDate startDate, LocalDate endDate) {
        String query = "code=" + encode(toNeteaseCode(stockCode))
                + "&start=" + formatDate(startDate)
                + "&end=" + formatDate(endDate)
                + "&fields=" + encode(FIELDS);

        return baseRequest(URI.create(HISTORY_URL + "?" + query))
                .header("Referer", "http://quotes.money.163.com/")
                .build();
    }

    private List<DailyMarketData> parseResponse(StockCode requestedStockCode, String responseBody) {
        if (responseBody == null || responseBody.isBlank()) {
            return List.of();
        }

        String[] lines = responseBody.split("\\R");
        if (lines.length <= 1) {
            return List.of();
        }

        List<DailyMarketData> result = new ArrayList<>(lines.length - 1);
        for (int index = 1; index < lines.length; index++) {
            if (lines[index].isBlank()) {
                continue;
            }
            result.add(parseCsvLine(requestedStockCode, lines[index]));
        }
        return result;
    }

    private DailyMarketData parseCsvLine(StockCode requestedStockCode, String line) {
        List<String> columns = splitCsvLine(line);
        if (columns.size() < 8) {
            throw new IllegalArgumentException("Netease history field count is less than 8: " + line);
        }

        String rawCode = normalizeNeteaseStockCode(columns.get(1), requestedStockCode);
        BigDecimal amountInWan = yuanToWan(parseNullableDecimal(columns.get(7)));
        return new DailyMarketData(
                StockCode.of(rawCode),
                columns.get(2),
                LocalDate.parse(columns.get(0)),
                parseRequiredDecimal(columns.get(3), "closePrice"),
                parseRequiredDecimal(columns.get(4), "highPrice"),
                parseRequiredDecimal(columns.get(5), "lowPrice"),
                amountInWan,
                parseNullableDecimal(columns.get(6))
        );
    }

    private List<String> splitCsvLine(String line) {
        List<String> columns = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean quoted = false;
        for (int index = 0; index < line.length(); index++) {
            char currentChar = line.charAt(index);
            if (currentChar == '"') {
                quoted = !quoted;
            } else if (currentChar == ',' && !quoted) {
                columns.add(current.toString().trim());
                current.setLength(0);
            } else {
                current.append(currentChar);
            }
        }
        columns.add(current.toString().trim());
        return columns;
    }

    private String normalizeNeteaseStockCode(String rawValue, StockCode fallbackStockCode) {
        if (rawValue == null || rawValue.isBlank()) {
            return fallbackStockCode.value();
        }

        String digits = rawValue.replaceAll("\\D", "");
        if (digits.length() >= 6) {
            return digits.substring(digits.length() - 6);
        }
        return fallbackStockCode.value();
    }
}
