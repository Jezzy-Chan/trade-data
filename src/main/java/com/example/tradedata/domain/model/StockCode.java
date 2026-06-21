package com.example.tradedata.domain.model;

import java.util.Locale;

public record StockCode(String value) {

    public StockCode {
        value = normalize(value);
    }

    public static StockCode of(String rawCode) {
        return new StockCode(rawCode);
    }

    public boolean isShanghaiMarket() {
        return value.startsWith("6");
    }

    public boolean isShenzhenMarket() {
        return value.matches("[023]\\d{5}");
    }

    public boolean isBeijingMarket() {
        return value.matches("[489]\\d{5}");
    }

    private static String normalize(String rawCode) {
        if (rawCode == null || rawCode.isBlank()) {
            throw new IllegalArgumentException("stockCode must not be blank");
        }

        String normalized = rawCode.trim().toLowerCase(Locale.ROOT);
        if (normalized.startsWith("sh") || normalized.startsWith("sz") || normalized.startsWith("bj")) {
            normalized = normalized.substring(2);
        }

        if (!normalized.matches("\\d{6}")) {
            throw new IllegalArgumentException("stockCode must be a 6-digit A-share code");
        }
        return normalized;
    }
}
