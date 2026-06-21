package com.example.tradedata.application.service;

import com.example.tradedata.application.port.out.KLineBatchSink;
import com.example.tradedata.application.port.out.KLineTaskFetcher;
import com.example.tradedata.application.port.out.MarketDataTaskStateStore;
import com.example.tradedata.domain.model.KLineInterval;
import com.example.tradedata.domain.model.MarketDataTask;
import com.example.tradedata.domain.model.StandardKLine;
import com.example.tradedata.domain.model.StockCode;
import com.example.tradedata.infrastructure.wash.DataWashInterceptor;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Service
public class MarketDataTaskCoordinator {

    private static final Logger log = LoggerFactory.getLogger(MarketDataTaskCoordinator.class);

    private final MarketDataTaskStateStore taskStateStore;
    private final ObjectProvider<KLineTaskFetcher> taskFetcherProvider;
    private final DataWashInterceptor dataWashInterceptor;
    private final KLineBatchSink kLineBatchSink;
    private final int maxConcurrentTasks;

    public MarketDataTaskCoordinator(
            MarketDataTaskStateStore taskStateStore,
            ObjectProvider<KLineTaskFetcher> taskFetcherProvider,
            DataWashInterceptor dataWashInterceptor,
            KLineBatchSink kLineBatchSink,
            @Value("${market.coordinator.max-concurrent-tasks:128}") int maxConcurrentTasks
    ) {
        this.taskStateStore = taskStateStore;
        this.taskFetcherProvider = taskFetcherProvider;
        this.dataWashInterceptor = dataWashInterceptor;
        this.kLineBatchSink = kLineBatchSink;
        this.maxConcurrentTasks = Math.max(1, maxConcurrentTasks);
    }

    public void seedTasks(
            Collection<String> rawStockCodes,
            LocalDate startDate,
            LocalDate endDate,
            KLineInterval interval
    ) {
        Objects.requireNonNull(rawStockCodes, "rawStockCodes must not be null");
        Objects.requireNonNull(startDate, "startDate must not be null");
        Objects.requireNonNull(endDate, "endDate must not be null");
        Objects.requireNonNull(interval, "interval must not be null");
        if (endDate.isBefore(startDate)) {
            throw new IllegalArgumentException("endDate must not be before startDate");
        }

        List<MarketDataTask> tasks = new ArrayList<>();
        for (String rawStockCode : rawStockCodes) {
            StockCode stockCode = StockCode.of(rawStockCode);
            LocalDate tradeDate = startDate;
            while (!tradeDate.isAfter(endDate)) {
                tasks.add(MarketDataTask.pending(stockCode, tradeDate, interval));
                tradeDate = tradeDate.plusDays(1);
            }
        }
        taskStateStore.ensureTasks(tasks);
        log.info("Seeded market data tasks, stockCount={}, taskCount={}, startDate={}, endDate={}, interval={}",
                rawStockCodes.size(), tasks.size(), startDate, endDate, interval);
    }

    public CompletableFuture<CoordinatorRunSummary> runPendingOnce(int taskLimit) {
        KLineTaskFetcher taskFetcher = taskFetcherProvider.getIfAvailable();
        if (taskFetcher == null) {
            return CompletableFuture.failedFuture(
                    new IllegalStateException("No KLineTaskFetcher bean is available for MarketDataTaskCoordinator")
            );
        }

        List<MarketDataTask> tasks = taskStateStore.loadRunnableTasks(Math.max(1, taskLimit));
        return Flux.fromIterable(tasks)
                .flatMap(task -> processTask(taskFetcher, task), maxConcurrentTasks)
                .collectList()
                .map(results -> summarize(tasks.size(), results))
                .toFuture();
    }

    private Mono<TaskExecutionResult> processTask(KLineTaskFetcher taskFetcher, MarketDataTask task) {
        return Mono.defer(() -> {
            boolean markedRunning = taskStateStore.markRunning(task.stockCode(), task.tradeDate(), task.interval());
            if (!markedRunning) {
                return Mono.just(TaskExecutionResult.skip());
            }

            return taskFetcher.fetch(task)
                    .map(kLines -> persistCleanData(task, kLines))
                    .doOnSuccess(result -> taskStateStore.markSuccess(
                            task.stockCode(),
                            task.tradeDate(),
                            task.interval()
                    ))
                    .onErrorResume(ex -> {
                        taskStateStore.markFailed(
                                task.stockCode(),
                                task.tradeDate(),
                                task.interval(),
                                ex.getMessage()
                        );
                        log.warn("Market data task failed, stockCode={}, tradeDate={}, interval={}, reason={}",
                                task.stockCode().value(), task.tradeDate(), task.interval(), ex.getMessage());
                        return Mono.just(TaskExecutionResult.failure());
                    });
        });
    }

    private TaskExecutionResult persistCleanData(MarketDataTask task, List<StandardKLine> kLines) {
        int accepted = 0;
        int rejected = 0;
        for (StandardKLine kLine : kLines) {
            String rawPayload = task.stockCode().value() + "|" + task.tradeDate() + "|" + task.interval();
            if (dataWashInterceptor.wash(kLine, rawPayload).isPresent()) {
                kLineBatchSink.enqueue(kLine);
                accepted++;
            } else {
                rejected++;
            }
        }
        return TaskExecutionResult.success(accepted, rejected);
    }

    private CoordinatorRunSummary summarize(int scannedTasks, List<TaskExecutionResult> results) {
        int processed = 0;
        int succeeded = 0;
        int failed = 0;
        int skipped = 0;
        int accepted = 0;
        int rejected = 0;

        for (TaskExecutionResult result : results) {
            processed += result.processed ? 1 : 0;
            succeeded += result.succeeded ? 1 : 0;
            failed += result.failed ? 1 : 0;
            skipped += result.skipped ? 1 : 0;
            accepted += result.acceptedKLines;
            rejected += result.rejectedKLines;
        }
        return new CoordinatorRunSummary(scannedTasks, processed, succeeded, failed, skipped, accepted, rejected);
    }

    private record TaskExecutionResult(
            boolean processed,
            boolean succeeded,
            boolean failed,
            boolean skipped,
            int acceptedKLines,
            int rejectedKLines
    ) {

        private static TaskExecutionResult success(int acceptedKLines, int rejectedKLines) {
            return new TaskExecutionResult(true, true, false, false, acceptedKLines, rejectedKLines);
        }

        private static TaskExecutionResult failure() {
            return new TaskExecutionResult(true, false, true, false, 0, 0);
        }

        private static TaskExecutionResult skip() {
            return new TaskExecutionResult(false, false, false, true, 0, 0);
        }
    }
}
