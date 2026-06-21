package com.example.tradedata.infrastructure.marketdata.provider;

import com.example.tradedata.domain.model.StockCode;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;

abstract class MarketDataProviderSupport {

    protected static final BigDecimal YUAN_PER_WAN = new BigDecimal("10000");
    protected static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(10);
    protected static final Duration REALTIME_REQUEST_TIMEOUT = Duration.ofSeconds(5);
    protected static final String BROWSER_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
                    + "(KHTML, like Gecko) Chrome/126.0 Safari/537.36";

    protected HttpRequest.Builder baseRequest(URI uri) {
        return HttpRequest.newBuilder(uri)
                .timeout(REQUEST_TIMEOUT)
                .header("Accept", "application/json,text/plain,*/*")
                .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
                .header("User-Agent", BROWSER_USER_AGENT)
                .GET();
    }

    protected String toEastmoneySecId(StockCode stockCode) {
        if (stockCode.isShanghaiMarket()) {
            return "1." + stockCode.value();
        }
        if (stockCode.isShenzhenMarket() || stockCode.isBeijingMarket()) {
            return "0." + stockCode.value();
        }
        throw new IllegalArgumentException("Unsupported A-share stock code: " + stockCode.value());
    }

    protected String toMarketPrefixedCode(StockCode stockCode) {
        if (stockCode.isShanghaiMarket()) {
            return "sh" + stockCode.value();
        }
        if (stockCode.isShenzhenMarket()) {
            return "sz" + stockCode.value();
        }
        if (stockCode.isBeijingMarket()) {
            return "bj" + stockCode.value();
        }
        throw new IllegalArgumentException("Unsupported A-share stock code: " + stockCode.value());
    }

    protected String toNeteaseCode(StockCode stockCode) {
        if (stockCode.isShanghaiMarket()) {
            return "0" + stockCode.value();
        }
        if (stockCode.isShenzhenMarket()) {
            return "1" + stockCode.value();
        }
        throw new IllegalArgumentException("Netease source does not support stock code: " + stockCode.value());
    }

    protected String formatDate(LocalDate date) {
        return date.toString().replace("-", "");
    }

    protected String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    protected BigDecimal parseRequiredDecimal(String rawValue, String fieldName) {
        BigDecimal value = parseNullableDecimal(rawValue);
        if (value == null) {
            throw new IllegalArgumentException("Market data field is blank: " + fieldName);
        }
        return value;
    }

    protected BigDecimal parseNullableDecimal(String rawValue) {
        if (rawValue == null || rawValue.isBlank()) {
            return null;
        }

        String normalized = rawValue.trim();
        if ("-".equals(normalized) || "null".equalsIgnoreCase(normalized)) {
            return null;
        }
        return new BigDecimal(normalized);
    }

    protected BigDecimal parseRequiredScaledDecimal(String rawValue, int scale, String fieldName) {
        BigDecimal value = parseNullableScaledDecimal(rawValue, scale);
        if (value == null) {
            throw new IllegalArgumentException("Market data field is blank: " + fieldName);
        }
        return value;
    }

    protected BigDecimal parseNullableScaledDecimal(String rawValue, int scale) {
        if (rawValue != null && rawValue.contains(".")) {
            return parseNullableDecimal(rawValue);
        }

        BigDecimal value = parseNullableDecimal(rawValue);
        if (value == null) {
            return null;
        }
        return value.divide(BigDecimal.TEN.pow(scale), scale, RoundingMode.HALF_UP);
    }

    protected BigDecimal yuanToWan(BigDecimal amountInYuan) {
        if (amountInYuan == null) {
            return null;
        }
        return amountInYuan.divide(YUAN_PER_WAN, 2, RoundingMode.HALF_UP);
    }
}
