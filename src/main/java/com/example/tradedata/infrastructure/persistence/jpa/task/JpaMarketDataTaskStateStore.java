package com.example.tradedata.infrastructure.persistence.jpa.task;

import com.example.tradedata.application.port.out.MarketDataTaskStateStore;
import com.example.tradedata.domain.model.KLineInterval;
import com.example.tradedata.domain.model.MarketDataTask;
import com.example.tradedata.domain.model.StockCode;
import com.example.tradedata.domain.model.TaskStatus;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JpaMarketDataTaskStateStore implements MarketDataTaskStateStore {

    private final SpringDataMarketDataTaskJpaRepository repository;

    public JpaMarketDataTaskStateStore(SpringDataMarketDataTaskJpaRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional
    public void ensureTasks(Collection<MarketDataTask> tasks) {
        List<MarketDataTaskJpaEntity> newTasks = tasks.stream()
                .filter(task -> repository.findByStockCodeAndTradeDateAndInterval(
                        task.stockCode().value(),
                        task.tradeDate(),
                        task.interval()
                ).isEmpty())
                .map(task -> new MarketDataTaskJpaEntity(
                        task.stockCode().value(),
                        task.tradeDate(),
                        task.interval(),
                        task.status()
                ))
                .toList();
        repository.saveAll(newTasks);
    }

    @Override
    public List<MarketDataTask> loadRunnableTasks(int limit) {
        return repository.findRunnable(
                        List.of(TaskStatus.PENDING, TaskStatus.FAILED),
                        PageRequest.of(0, Math.max(1, limit))
                )
                .stream()
                .map(this::toDomain)
                .toList();
    }

    @Override
    @Transactional
    public boolean markRunning(StockCode stockCode, LocalDate tradeDate, KLineInterval interval) {
        return repository.markRunning(
                stockCode.value(),
                tradeDate,
                interval,
                TaskStatus.RUNNING,
                List.of(TaskStatus.PENDING, TaskStatus.FAILED)
        ) == 1;
    }

    @Override
    @Transactional
    public void markSuccess(StockCode stockCode, LocalDate tradeDate, KLineInterval interval) {
        repository.updateStatus(stockCode.value(), tradeDate, interval, TaskStatus.SUCCESS, "");
    }

    @Override
    @Transactional
    public void markFailed(StockCode stockCode, LocalDate tradeDate, KLineInterval interval, String reason) {
        repository.updateStatus(stockCode.value(), tradeDate, interval, TaskStatus.FAILED, abbreviate(reason));
    }

    @Override
    public Optional<MarketDataTask> find(StockCode stockCode, LocalDate tradeDate, KLineInterval interval) {
        return repository.findByStockCodeAndTradeDateAndInterval(stockCode.value(), tradeDate, interval)
                .map(this::toDomain);
    }

    private MarketDataTask toDomain(MarketDataTaskJpaEntity entity) {
        return new MarketDataTask(
                StockCode.of(entity.getStockCode()),
                entity.getTradeDate(),
                entity.getInterval(),
                entity.getStatus(),
                entity.getAttemptCount(),
                entity.getLastError(),
                entity.getUpdatedAt()
        );
    }

    private String abbreviate(String reason) {
        if (reason == null) {
            return "";
        }
        return reason.length() <= 2000 ? reason : reason.substring(0, 2000);
    }
}
