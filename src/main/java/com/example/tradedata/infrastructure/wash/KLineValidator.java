package com.example.tradedata.infrastructure.wash;

import com.example.tradedata.domain.model.KLineValidationResult;
import com.example.tradedata.domain.model.StandardKLine;
import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class KLineValidator {

    private static final BigDecimal ZERO = BigDecimal.ZERO;
    private static final BigDecimal LIMIT_TOLERANCE = new BigDecimal("0.005");

    private final PriceLimitRule priceLimitRule;

    public KLineValidator(PriceLimitRule priceLimitRule) {
        this.priceLimitRule = priceLimitRule;
    }

    public KLineValidationResult validate(StandardKLine kLine) {
        List<String> violations = new ArrayList<>();

        if (kLine.highPrice().compareTo(kLine.lowPrice()) < 0) {
            violations.add("highPrice must be greater than or equal to lowPrice");
        }
        if (kLine.openPrice().compareTo(kLine.lowPrice()) < 0 || kLine.openPrice().compareTo(kLine.highPrice()) > 0) {
            violations.add("openPrice must be within [lowPrice, highPrice]");
        }
        if (kLine.closePrice().compareTo(kLine.lowPrice()) < 0 || kLine.closePrice().compareTo(kLine.highPrice()) > 0) {
            violations.add("closePrice must be within [lowPrice, highPrice]");
        }
        validateNonNegative(kLine.volume(), "volume", violations);
        validateNonNegative(kLine.turnoverAmount(), "turnoverAmount", violations);
        validateNonNegative(kLine.turnoverRate(), "turnoverRate", violations);
        validatePriceLimit(kLine, violations);

        if (violations.isEmpty()) {
            return KLineValidationResult.passed();
        }
        return KLineValidationResult.failed(violations);
    }

    private void validateNonNegative(BigDecimal value, String fieldName, List<String> violations) {
        if (value != null && value.compareTo(ZERO) < 0) {
            violations.add(fieldName + " must be non-negative");
        }
    }

    private void validatePriceLimit(StandardKLine kLine, List<String> violations) {
        BigDecimal referencePrice = kLine.openPrice();
        if (referencePrice.compareTo(ZERO) <= 0) {
            violations.add("openPrice must be positive for price-limit validation");
            return;
        }

        BigDecimal maxAllowedRatio = priceLimitRule.maxChangeRatio(kLine).add(LIMIT_TOLERANCE);
        if (changeRatio(referencePrice, kLine.highPrice()).compareTo(maxAllowedRatio) > 0) {
            violations.add("highPrice change ratio exceeds price limit");
        }
        if (changeRatio(referencePrice, kLine.lowPrice()).compareTo(maxAllowedRatio) > 0) {
            violations.add("lowPrice change ratio exceeds price limit");
        }
    }

    private BigDecimal changeRatio(BigDecimal referencePrice, BigDecimal currentPrice) {
        return currentPrice.subtract(referencePrice)
                .abs()
                .divide(referencePrice, MathContext.DECIMAL64);
    }
}
