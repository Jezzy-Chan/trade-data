package com.example.tradedata.infrastructure.wash;

import com.example.tradedata.application.port.out.DeadLetterQueue;
import com.example.tradedata.domain.model.DirtyKLineRecord;
import com.example.tradedata.domain.model.KLineValidationResult;
import com.example.tradedata.domain.model.StandardKLine;
import java.time.LocalDateTime;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class DataWashInterceptor {

    private static final Logger log = LoggerFactory.getLogger(DataWashInterceptor.class);

    private final KLineValidator kLineValidator;
    private final DeadLetterQueue deadLetterQueue;

    public DataWashInterceptor(KLineValidator kLineValidator, DeadLetterQueue deadLetterQueue) {
        this.kLineValidator = kLineValidator;
        this.deadLetterQueue = deadLetterQueue;
    }

    public Optional<StandardKLine> wash(StandardKLine kLine, String rawPayload) {
        KLineValidationResult validationResult = kLineValidator.validate(kLine);
        if (validationResult.valid()) {
            return Optional.of(kLine);
        }

        String reason = String.join("; ", validationResult.violations());
        deadLetterQueue.publish(new DirtyKLineRecord(
                kLine.stockCode().value(),
                kLine.tradeDate().toString(),
                kLine.source(),
                reason,
                rawPayload,
                LocalDateTime.now()
        ));
        log.warn("Rejected dirty market data, stockCode={}, tradeDate={}, source={}, reason={}",
                kLine.stockCode().value(), kLine.tradeDate(), kLine.source(), reason);
        return Optional.empty();
    }
}
