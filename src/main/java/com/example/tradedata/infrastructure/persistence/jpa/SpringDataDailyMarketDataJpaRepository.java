package com.example.tradedata.infrastructure.persistence.jpa;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SpringDataDailyMarketDataJpaRepository
        extends JpaRepository<DailyMarketDataJpaEntity, Long> {

    Optional<DailyMarketDataJpaEntity> findByStockCodeAndTradeDate(String stockCode, LocalDate tradeDate);

    @Query("""
            select distinct d.stockCode
            from DailyMarketDataJpaEntity d
            where d.stockCode is not null
            order by d.stockCode
            """)
    List<String> findDistinctStockCodes();

    @Query(value = """
            select distinct stock_code
            from public.daily_market_data
            where stock_code is not null
              and close_price > :minClosePrice
            order by stock_code
            """, nativeQuery = true)
    List<String> findStockCodesWithAnyClosePriceGreaterThan(
            @Param("minClosePrice") BigDecimal minClosePrice
    );

    @Query("""
            select d.tradeDate
            from DailyMarketDataJpaEntity d
            where d.stockCode = :stockCode
              and d.tradeDate between :startDate and :endDate
              and d.closePrice is not null
            """)
    List<LocalDate> findExistingTradeDates(
            @Param("stockCode") String stockCode,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate
    );

    List<DailyMarketDataJpaEntity> findByStockCodeAndTradeDateBetween(
            String stockCode,
            LocalDate startDate,
            LocalDate endDate
    );
}
