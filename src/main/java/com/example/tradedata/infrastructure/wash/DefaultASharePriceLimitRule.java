package com.example.tradedata.infrastructure.wash;

import com.example.tradedata.domain.model.StandardKLine;
import java.math.BigDecimal;
import org.springframework.stereotype.Component;

@Component
public class DefaultASharePriceLimitRule implements PriceLimitRule {

    private static final BigDecimal MAIN_BOARD_LIMIT = new BigDecimal("0.10");
    private static final BigDecimal REGISTRATION_BOARD_LIMIT = new BigDecimal("0.20");
    private static final BigDecimal BEIJING_BOARD_LIMIT = new BigDecimal("0.30");

    @Override
    public BigDecimal maxChangeRatio(StandardKLine kLine) {
        String code = kLine.stockCode().value();
        if (code.startsWith("30") || code.startsWith("68")) {
            return REGISTRATION_BOARD_LIMIT;
        }
        if (code.startsWith("4") || code.startsWith("8") || code.startsWith("9")) {
            return BEIJING_BOARD_LIMIT;
        }
        return MAIN_BOARD_LIMIT;
    }
}
