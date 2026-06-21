package com.example.tradedata.infrastructure.persistence.jpa.task;

import com.example.tradedata.domain.model.KLineInterval;
import com.example.tradedata.domain.model.TaskStatus;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SpringDataMarketDataTaskJpaRepository
        extends JpaRepository<MarketDataTaskJpaEntity, Long> {

    Optional<MarketDataTaskJpaEntity> findByStockCodeAndTradeDateAndInterval(
            String stockCode,
            LocalDate tradeDate,
            KLineInterval interval
    );

    @Query("""
            select t
            from MarketDataTaskJpaEntity t
            where t.status in :statuses
            order by t.updatedAt asc, t.stockCode asc, t.tradeDate asc
            """)
    List<MarketDataTaskJpaEntity> findRunnable(
            @Param("statuses") Collection<TaskStatus> statuses,
            Pageable pageable
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update MarketDataTaskJpaEntity t
            set t.status = :runningStatus,
                t.attemptCount = t.attemptCount + 1,
                t.lastError = '',
                t.updatedAt = current_timestamp
            where t.stockCode = :stockCode
              and t.tradeDate = :tradeDate
              and t.interval = :interval
              and t.status in :eligibleStatuses
            """)
    int markRunning(
            @Param("stockCode") String stockCode,
            @Param("tradeDate") LocalDate tradeDate,
            @Param("interval") KLineInterval interval,
            @Param("runningStatus") TaskStatus runningStatus,
            @Param("eligibleStatuses") Collection<TaskStatus> eligibleStatuses
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update MarketDataTaskJpaEntity t
            set t.status = :status,
                t.lastError = :lastError,
                t.updatedAt = current_timestamp
            where t.stockCode = :stockCode
              and t.tradeDate = :tradeDate
              and t.interval = :interval
            """)
    int updateStatus(
            @Param("stockCode") String stockCode,
            @Param("tradeDate") LocalDate tradeDate,
            @Param("interval") KLineInterval interval,
            @Param("status") TaskStatus status,
            @Param("lastError") String lastError
    );
}
