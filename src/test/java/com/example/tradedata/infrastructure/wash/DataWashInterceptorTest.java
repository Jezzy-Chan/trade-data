package com.example.tradedata.infrastructure.wash;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.tradedata.application.port.out.DeadLetterQueue;
import com.example.tradedata.domain.model.DirtyKLineRecord;
import com.example.tradedata.domain.model.KLineInterval;
import com.example.tradedata.domain.model.StandardKLine;
import com.example.tradedata.domain.model.StockCode;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class DataWashInterceptorTest {

    @Test
    void shouldAcceptValidKLine() {
        InMemoryDeadLetterQueue deadLetterQueue = new InMemoryDeadLetterQueue();
        DataWashInterceptor interceptor = new DataWashInterceptor(
                new KLineValidator(new DefaultASharePriceLimitRule()),
                deadLetterQueue
        );

        assertThat(interceptor.wash(validKLine(), "raw")).isPresent();
        assertThat(deadLetterQueue.records).isEmpty();
    }

    @Test
    void shouldRejectDirtyKLineAndPublishDeadLetter() {
        InMemoryDeadLetterQueue deadLetterQueue = new InMemoryDeadLetterQueue();
        DataWashInterceptor interceptor = new DataWashInterceptor(
                new KLineValidator(new DefaultASharePriceLimitRule()),
                deadLetterQueue
        );

        StandardKLine dirty = new StandardKLine(
                StockCode.of("600519"),
                "Kweichow Moutai",
                LocalDate.of(2026, 6, 18),
                KLineInterval.DAY,
                decimal("100.00"),
                decimal("90.00"),
                decimal("80.00"),
                decimal("120.00"),
                decimal("-1.00"),
                decimal("10.00"),
                decimal("0.10"),
                "test",
                LocalDateTime.now()
        );

        assertThat(interceptor.wash(dirty, "raw-payload")).isEmpty();
        assertThat(deadLetterQueue.records).hasSize(1);
        assertThat(deadLetterQueue.records.get(0).reason())
                .contains("highPrice must be greater than or equal to lowPrice")
                .contains("volume must be non-negative");
    }

    private StandardKLine validKLine() {
        return new StandardKLine(
                StockCode.of("600519"),
                "Kweichow Moutai",
                LocalDate.of(2026, 6, 18),
                KLineInterval.DAY,
                decimal("100.00"),
                decimal("101.00"),
                decimal("102.00"),
                decimal("99.00"),
                decimal("1000.00"),
                decimal("100000.00"),
                decimal("0.1000"),
                "test",
                LocalDateTime.now()
        );
    }

    private BigDecimal decimal(String value) {
        return new BigDecimal(value);
    }

    private static final class InMemoryDeadLetterQueue implements DeadLetterQueue {

        private final List<DirtyKLineRecord> records = new ArrayList<>();

        @Override
        public void publish(DirtyKLineRecord dirtyRecord) {
            records.add(dirtyRecord);
        }
    }
}
