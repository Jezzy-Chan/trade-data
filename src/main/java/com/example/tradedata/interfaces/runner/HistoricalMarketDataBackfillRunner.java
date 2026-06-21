package com.example.tradedata.interfaces.runner;

import com.example.tradedata.application.service.HistoricalMarketDataBackfillService;
import com.example.tradedata.domain.model.BackfillTargetCriteria;
import com.example.tradedata.domain.model.HistoricalBackfillResult;
import com.example.tradedata.domain.model.StockCode;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(prefix = "market.history-backfill", name = "enabled", havingValue = "true")
public class HistoricalMarketDataBackfillRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(HistoricalMarketDataBackfillRunner.class);

    private final HistoricalMarketDataBackfillService backfillService;
    private final LocalDate startDate;
    private final String endDateText;
    private final int maxStocks;
    private final String minClosePriceText;
    private final int threadCount;
    private final long minDelayMillis;
    private final long maxDelayMillis;
    private final int maxConsecutiveFailures;
    private final boolean printOnly;
    private final int printLimit;
    private final boolean onlyMissing;

    public HistoricalMarketDataBackfillRunner(
            HistoricalMarketDataBackfillService backfillService,
            @Value("${market.history-backfill.start-date:2026-01-01}") LocalDate startDate,
            @Value("${market.history-backfill.end-date:}") String endDateText,
            @Value("${market.history-backfill.max-stocks:0}") int maxStocks,
            @Value("${market.history-backfill.min-close-price:}") String minClosePriceText,
            @Value("${market.history-backfill.thread-count:10}") int threadCount,
            @Value("${market.history-backfill.min-delay-ms:0}") long minDelayMillis,
            @Value("${market.history-backfill.max-delay-ms:0}") long maxDelayMillis,
            @Value("${market.history-backfill.max-consecutive-failures:5}") int maxConsecutiveFailures,
            @Value("${market.history-backfill.print-only:false}") boolean printOnly,
            @Value("${market.history-backfill.print-limit:200}") int printLimit,
            @Value("${market.history-backfill.only-missing:true}") boolean onlyMissing
    ) {
        this.backfillService = backfillService;
        this.startDate = startDate;
        this.endDateText = endDateText;
        this.maxStocks = maxStocks;
        this.minClosePriceText = minClosePriceText;
        this.threadCount = threadCount;
        this.minDelayMillis = minDelayMillis;
        this.maxDelayMillis = maxDelayMillis;
        this.maxConsecutiveFailures = maxConsecutiveFailures;
        this.printOnly = printOnly;
        this.printLimit = printLimit;
        this.onlyMissing = onlyMissing;
    }

    @Override
    public void run(ApplicationArguments args) {
        BackfillTargetCriteria criteria = new BackfillTargetCriteria(
                startDate,
                resolveEndDate(),
                resolveMinClosePrice(),
                onlyMissing
        );

        if (printOnly) {
            printTargets(criteria);
            return;
        }

        HistoricalBackfillResult result = backfillService.backfillExistingStocks(
                criteria,
                maxStocks,
                threadCount,
                minDelayMillis,
                maxDelayMillis,
                maxConsecutiveFailures
        );
        log.info("Historical backfill runner completed, result={}", result);
    }

    private void printTargets(BackfillTargetCriteria criteria) {
        List<StockCode> targets = backfillService.findTargetStockCodes(criteria, maxStocks);
        int limit = Math.min(Math.max(printLimit, 0), targets.size());
        log.info("Matched historical backfill targets, count={}, showing={}", targets.size(), limit);
        for (int index = 0; index < limit; index++) {
            log.info("Historical backfill target: {}", targets.get(index).value());
        }
    }

    private LocalDate resolveEndDate() {
        if (endDateText == null || endDateText.isBlank()) {
            return LocalDate.now();
        }
        return LocalDate.parse(endDateText.trim());
    }

    private BigDecimal resolveMinClosePrice() {
        if (minClosePriceText == null || minClosePriceText.isBlank()) {
            return null;
        }
        return new BigDecimal(minClosePriceText.trim());
    }
}
