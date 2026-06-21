package com.example.tradedata.application.service;

import com.example.tradedata.application.port.out.DailyMarketDataRepositoryPort;
import com.example.tradedata.application.port.out.HistoricalMarketDataPort;
import com.example.tradedata.domain.model.BackfillTargetCriteria;
import com.example.tradedata.domain.model.DailyMarketData;
import com.example.tradedata.domain.model.HistoricalBackfillResult;
import com.example.tradedata.domain.model.StockCode;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletionService;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class HistoricalMarketDataBackfillService {

    private static final Logger log = LoggerFactory.getLogger(HistoricalMarketDataBackfillService.class);

    private final DailyMarketDataRepositoryPort repositoryPort;
    private final HistoricalMarketDataPort historicalMarketDataPort;

    public HistoricalMarketDataBackfillService(
            DailyMarketDataRepositoryPort repositoryPort,
            HistoricalMarketDataPort historicalMarketDataPort
    ) {
        this.repositoryPort = repositoryPort;
        this.historicalMarketDataPort = historicalMarketDataPort;
    }

    public HistoricalBackfillResult backfillExistingStocks(
            BackfillTargetCriteria criteria,
            int maxStocks,
            int threadCount,
            long minDelayMillis,
            long maxDelayMillis,
            int maxConsecutiveFailures
    ) {
        List<StockCode> stockCodes = repositoryPort.findBackfillTargets(criteria);
        List<StockCode> targetStockCodes = limitStockCodes(stockCodes, maxStocks);
        int workerCount = Math.max(1, threadCount);

        log.info("""
                        Starting historical market data backfill, stockCount={}, targetCount={}, \
                        startDate={}, endDate={}, minClosePrice={}, threadCount={}, onlyMissing={}\
                        """,
                stockCodes.size(),
                targetStockCodes.size(),
                criteria.startDate(),
                criteria.endDate(),
                criteria.minClosePrice(),
                workerCount,
                criteria.onlyMissing());

        BackfillCounters counters = executeBackfill(
                targetStockCodes,
                criteria,
                workerCount,
                minDelayMillis,
                maxDelayMillis,
                maxConsecutiveFailures
        );

        HistoricalBackfillResult result = new HistoricalBackfillResult(
                stockCodes.size(),
                targetStockCodes.size(),
                counters.succeededStocks,
                counters.failedStocks,
                counters.savedRows
        );
        log.info("Finished historical market data backfill, result={}", result);
        return result;
    }

    public List<StockCode> findTargetStockCodes(BackfillTargetCriteria criteria, int maxStocks) {
        return limitStockCodes(repositoryPort.findBackfillTargets(criteria), maxStocks);
    }

    private BackfillCounters executeBackfill(
            List<StockCode> targetStockCodes,
            BackfillTargetCriteria criteria,
            int workerCount,
            long minDelayMillis,
            long maxDelayMillis,
            int maxConsecutiveFailures
    ) {
        ExecutorService executor = Executors.newFixedThreadPool(workerCount);
        CompletionService<StockBackfillResult> completionService = new ExecutorCompletionService<>(executor);
        int submittedTasks = 0;

        try {
            for (StockCode stockCode : targetStockCodes) {
                completionService.submit(backfillTask(stockCode, criteria, minDelayMillis, maxDelayMillis));
                submittedTasks++;
            }

            return collectResults(completionService, executor, submittedTasks, maxConsecutiveFailures);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            executor.shutdownNow();
            throw new IllegalStateException("Historical market data backfill was interrupted", ex);
        } catch (ExecutionException ex) {
            executor.shutdownNow();
            throw new IllegalStateException("Historical market data backfill task failed unexpectedly", ex);
        } finally {
            executor.shutdownNow();
        }
    }

    private BackfillCounters collectResults(
            CompletionService<StockBackfillResult> completionService,
            ExecutorService executor,
            int submittedTasks,
            int maxConsecutiveFailures
    ) throws InterruptedException, ExecutionException {
        BackfillCounters counters = new BackfillCounters();

        for (int finishedTasks = 0; finishedTasks < submittedTasks; finishedTasks++) {
            StockBackfillResult stockResult = completionService.take().get();
            if (stockResult.succeeded()) {
                counters.succeededStocks++;
                counters.savedRows += stockResult.savedRows();
                counters.consecutiveFailures = 0;
                log.info("Backfilled historical data, stockCode={}, rows={}",
                        stockResult.stockCode().value(), stockResult.savedRows());
            } else {
                counters.failedStocks++;
                counters.consecutiveFailures++;
                log.error("Failed to backfill historical data, stockCode={}, consecutiveFailures={}",
                        stockResult.stockCode().value(), counters.consecutiveFailures);
                if (counters.consecutiveFailures >= maxConsecutiveFailures) {
                    log.error("Stopping historical market data backfill because consecutive failures reached {}",
                            maxConsecutiveFailures);
                    executor.shutdownNow();
                    break;
                }
            }
        }
        return counters;
    }

    private Callable<StockBackfillResult> backfillTask(
            StockCode stockCode,
            BackfillTargetCriteria criteria,
            long minDelayMillis,
            long maxDelayMillis
    ) {
        return () -> {
            pauseBeforeRequest(minDelayMillis, maxDelayMillis);
            Optional<List<DailyMarketData>> dailyData =
                    historicalMarketDataPort.fetchDailyKLines(stockCode, criteria.startDate(), criteria.endDate());
            if (dailyData.isEmpty()) {
                return StockBackfillResult.failed(stockCode);
            }

            List<DailyMarketData> dataToSave = filterExistingData(stockCode, criteria, dailyData.get());
            if (dataToSave.isEmpty()) {
                return StockBackfillResult.succeeded(stockCode, 0);
            }

            int savedRows = repositoryPort.upsertAll(dataToSave);
            return StockBackfillResult.succeeded(stockCode, savedRows);
        };
    }

    private List<DailyMarketData> filterExistingData(
            StockCode stockCode,
            BackfillTargetCriteria criteria,
            List<DailyMarketData> dailyData
    ) {
        if (!criteria.onlyMissing()) {
            return dailyData;
        }

        Set<LocalDate> existingTradeDates = repositoryPort.findExistingTradeDates(
                stockCode,
                criteria.startDate(),
                criteria.endDate()
        );
        if (existingTradeDates.isEmpty()) {
            return dailyData;
        }

        return dailyData.stream()
                .filter(data -> !existingTradeDates.contains(data.tradeDate()))
                .toList();
    }

    private List<StockCode> limitStockCodes(List<StockCode> stockCodes, int maxStocks) {
        if (maxStocks <= 0 || maxStocks >= stockCodes.size()) {
            return stockCodes;
        }
        return stockCodes.subList(0, maxStocks);
    }

    private void pauseBeforeRequest(long minDelayMillis, long maxDelayMillis) {
        long lowerBound = Math.max(0, minDelayMillis);
        long upperBound = Math.max(lowerBound, maxDelayMillis);
        long delayMillis = lowerBound == upperBound
                ? lowerBound
                : ThreadLocalRandom.current().nextLong(lowerBound, upperBound + 1);
        if (delayMillis <= 0) {
            return;
        }

        try {
            Thread.sleep(delayMillis);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Historical backfill was interrupted during request throttling", ex);
        }
    }

    private static final class BackfillCounters {
        private int succeededStocks;
        private int failedStocks;
        private int savedRows;
        private int consecutiveFailures;
    }

    private record StockBackfillResult(
            StockCode stockCode,
            boolean succeeded,
            int savedRows
    ) {

        private static StockBackfillResult succeeded(StockCode stockCode, int savedRows) {
            return new StockBackfillResult(stockCode, true, savedRows);
        }

        private static StockBackfillResult failed(StockCode stockCode) {
            return new StockBackfillResult(stockCode, false, 0);
        }
    }
}
