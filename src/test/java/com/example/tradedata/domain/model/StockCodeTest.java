package com.example.tradedata.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class StockCodeTest {

    @Test
    void shouldNormalizeExchangePrefixedCodeToPureSixDigitCode() {
        assertThat(StockCode.of("SH600519").value()).isEqualTo("600519");
        assertThat(StockCode.of("sz000001").value()).isEqualTo("000001");
        assertThat(StockCode.of(" bj920305 ").value()).isEqualTo("920305");
    }

    @Test
    void shouldRejectInvalidCode() {
        assertThatThrownBy(() -> StockCode.of("60051"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("6-digit");

        assertThatThrownBy(() -> StockCode.of("abc"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("6-digit");
    }
}
