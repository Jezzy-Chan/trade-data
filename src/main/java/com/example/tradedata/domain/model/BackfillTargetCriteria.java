package com.example.tradedata.domain.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

public record BackfillTargetCriteria(
        LocalDate startDate,
        LocalDate endDate,
        BigDecimal minClosePrice,
        boolean onlyMissing
) {

    public BackfillTargetCriteria {
        Objects.requireNonNull(startDate, "startDate must not be null");
        Objects.requireNonNull(endDate, "endDate must not be null");
        if (endDate.isBefore(startDate)) {
            throw new IllegalArgumentException("endDate must not be before startDate");
        }
    }

    public boolean hasMinClosePrice() {
        return minClosePrice != null && minClosePrice.compareTo(BigDecimal.ZERO) > 0;
    }
}
