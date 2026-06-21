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
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Component
@Order(20)
@ConditionalOnProperty(prefix = "market.data-source.sina", name = "enabled", havingValue = "true", matchIfMissing = true)
public class SinaRealtimeMarketDataProvider extends MarketDataProviderSupport
        implements RealtimeMarketDataProvider {

    private static final Logger log = LoggerFactory.getLogger(SinaRealtimeMarketDataProvider.class);
    private static final String QUOTE_URL = "https://hq.sinajs.cn/list=";
    private static final Charset SINA_CHARSET = Charset.forName("GBK");

    private final HttpClient httpClient;

    public SinaRealtimeMarketDataProvider(HttpClient marketDataHttpClient) {
        this.httpClient = marketDataHttpClient;
    }

    @Override
    public String sourceName() {
        return "sina";
    }

    @Override
    public Optional<DailyMarketData> fetchFinalDailyData(StockCode stockCode) {
        try {
            HttpResponse<String> response = httpClient.send(
                    buildRequest(stockCode),
                    HttpResponse.BodyHandlers.ofString(SINA_CHARSET)
            );
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                log.error("Sina quote request returned non-2xx status, stockCode={}, status={}",
                        stockCode.value(), response.statusCode());
                return Optional.empty();
            }
            return Optional.of(parseResponse(stockCode, response.body()));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            log.error("Sina quote request interrupted, stockCode={}", stockCode.value(), ex);
            return Optional.empty();
        } catch (IOException | RuntimeException ex) {
            log.error("Sina quote request or parse failed, stockCode={}, reason={}",
                    stockCode.value(), ex.getMessage());
            return Optional.empty();
        }
    }

    private HttpRequest buildRequest(StockCode stockCode) {
        return HttpRequest.newBuilder(URI.create(QUOTE_URL + encode(toMarketPrefixedCode(stockCode))))
                .timeout(REALTIME_REQUEST_TIMEOUT)
                .header("Referer", "https://finance.sina.com.cn/")
                .header("User-Agent", BROWSER_USER_AGENT)
                .GET()
                .build();
    }

    private DailyMarketData parseResponse(StockCode requestedStockCode, String responseBody) {
        if (responseBody == null || responseBody.isBlank() || !responseBody.contains("=\"")) {
            throw new IllegalArgumentException("Sina response is empty or invalid");
        }

        int startIndex = responseBody.indexOf("=\"") + 2;
        int endIndex = responseBody.indexOf("\";", startIndex);
        if (endIndex <= startIndex) {
            throw new IllegalArgumentException("Sina response cannot be parsed");
        }

        String[] items = responseBody.substring(startIndex, endIndex).split(",", -1);
        if (items.length < 31 || items[0].isBlank()) {
            throw new IllegalArgumentException("Sina quote field count is less than 31");
        }

        BigDecimal amountInWan = yuanToWan(parseNullableDecimal(items[9]));
        return new DailyMarketData(
                requestedStockCode,
                items[0],
                LocalDate.parse(items[30]),
                parseRequiredDecimal(items[3], "closePrice"),
                parseRequiredDecimal(items[4], "highPrice"),
                parseRequiredDecimal(items[5], "lowPrice"),
                amountInWan,
                null
        );
    }
}
