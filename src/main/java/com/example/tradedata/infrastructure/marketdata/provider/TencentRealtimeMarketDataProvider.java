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
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Component
@Order(10)
@ConditionalOnProperty(prefix = "market.data-source.tencent", name = "enabled", havingValue = "true", matchIfMissing = true)
public class TencentRealtimeMarketDataProvider extends MarketDataProviderSupport
        implements RealtimeMarketDataProvider {

    private static final Logger log = LoggerFactory.getLogger(TencentRealtimeMarketDataProvider.class);
    private static final String QUOTE_URL = "http://qt.gtimg.cn/q=";
    private static final Charset TENCENT_CHARSET = Charset.forName("GBK");
    private static final DateTimeFormatter TRADE_DATE_FORMATTER = DateTimeFormatter.BASIC_ISO_DATE;

    private final HttpClient httpClient;

    public TencentRealtimeMarketDataProvider(HttpClient marketDataHttpClient) {
        this.httpClient = marketDataHttpClient;
    }

    @Override
    public String sourceName() {
        return "tencent";
    }

    @Override
    public Optional<DailyMarketData> fetchFinalDailyData(StockCode stockCode) {
        try {
            HttpResponse<String> response = httpClient.send(
                    buildRequest(stockCode),
                    HttpResponse.BodyHandlers.ofString(TENCENT_CHARSET)
            );
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                log.error("Tencent quote request returned non-2xx status, stockCode={}, status={}",
                        stockCode.value(), response.statusCode());
                return Optional.empty();
            }
            return Optional.of(parseResponse(response.body()));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            log.error("Tencent quote request interrupted, stockCode={}", stockCode.value(), ex);
            return Optional.empty();
        } catch (IOException | RuntimeException ex) {
            log.error("Tencent quote request or parse failed, stockCode={}, reason={}",
                    stockCode.value(), ex.getMessage());
            return Optional.empty();
        }
    }

    private HttpRequest buildRequest(StockCode stockCode) {
        String encodedCode = encode(toMarketPrefixedCode(stockCode));
        return HttpRequest.newBuilder(URI.create(QUOTE_URL + encodedCode))
                .timeout(REALTIME_REQUEST_TIMEOUT)
                .header("User-Agent", BROWSER_USER_AGENT)
                .GET()
                .build();
    }

    private DailyMarketData parseResponse(String responseBody) {
        if (responseBody == null || responseBody.isBlank() || !responseBody.contains("=\"")) {
            throw new IllegalArgumentException("Tencent response is empty or invalid");
        }

        int startIndex = responseBody.indexOf("=\"") + 2;
        int endIndex = responseBody.indexOf("\";", startIndex);
        if (endIndex <= startIndex) {
            throw new IllegalArgumentException("Tencent response cannot be parsed");
        }

        String[] items = responseBody.substring(startIndex, endIndex).split("~", -1);
        return new DailyMarketData(
                StockCode.of(items[2]),
                items[1],
                parseTradeDate(items[30]),
                new BigDecimal(items[3]),
                new BigDecimal(items[33]),
                new BigDecimal(items[34]),
                new BigDecimal(items[37]),
                new BigDecimal(items[38])
        );
    }

    private LocalDate parseTradeDate(String tradeTimestamp) {
        if (tradeTimestamp == null || tradeTimestamp.length() < 8) {
            throw new DateTimeParseException("Invalid Tencent trade timestamp", tradeTimestamp, 0);
        }
        return LocalDate.parse(tradeTimestamp.substring(0, 8), TRADE_DATE_FORMATTER);
    }
}
