package com.example.tradedata.domain.model;

import java.util.List;

public record KLineValidationResult(
        boolean valid,
        List<String> violations
) {

    public static KLineValidationResult passed() {
        return new KLineValidationResult(true, List.of());
    }

    public static KLineValidationResult failed(List<String> violations) {
        return new KLineValidationResult(false, List.copyOf(violations));
    }
}
