package com.example.tradedata.infrastructure.wash;

import com.example.tradedata.domain.model.StandardKLine;
import java.math.BigDecimal;

public interface PriceLimitRule {

    BigDecimal maxChangeRatio(StandardKLine kLine);
}
