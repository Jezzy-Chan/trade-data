package com.example.tradedata.infrastructure.persistence.jpa;

import com.example.tradedata.application.port.out.DailyMarketDataRepositoryPort;
import com.example.tradedata.domain.model.BackfillTargetCriteria;
import com.example.tradedata.domain.model.DailyMarketData;
import com.example.tradedata.domain.model.StockCode;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JpaDailyMarketDataRepositoryAdapter implements DailyMarketDataRepositoryPort {

    private static final int DAILY_MARKET_DATA_BATCH_SIZE = 1000;
    private static final String UPSERT_SQL = """
            insert into daily_market_data (
                stock_code,
                stock_name,
                trade_date,
                close_price,
                high_price,
                low_price,
                turnover_volume,
                turnover_rate,
                created_at,
                updated_at
            ) values (?, ?, ?, ?, ?, ?, ?, ?, current_timestamp, current_timestamp)
            on conflict (stock_code, trade_date)
            do update set
                stock_name = excluded.stock_name,
                close_price = excluded.close_price,
                high_price = excluded.high_price,
                low_price = excluded.low_price,
                turnover_volume = excluded.turnover_volume,
                turnover_rate = excluded.turnover_rate,
                updated_at = current_timestamp
            """;

    private final SpringDataDailyMarketDataJpaRepository jpaRepository;
    private final JdbcTemplate jdbcTemplate;

    public JpaDailyMarketDataRepositoryAdapter(
            SpringDataDailyMarketDataJpaRepository jpaRepository,
            JdbcTemplate jdbcTemplate
    ) {
        this.jpaRepository = jpaRepository;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public Optional<DailyMarketData> findByStockCodeAndTradeDate(StockCode stockCode, LocalDate tradeDate) {
        return jpaRepository.findByStockCodeAndTradeDate(stockCode.value(), tradeDate)
                .map(DailyMarketDataJpaMapper::toDomain);
    }

    @Override
    public List<StockCode> findBackfillTargets(BackfillTargetCriteria criteria) {
        List<String> stockCodes;
        if (criteria.hasMinClosePrice()) {
            stockCodes = findPriceFilteredTargets(criteria);
        } else {
            stockCodes = jpaRepository.findDistinctStockCodes();
        }
        return stockCodes.stream().map(StockCode::of).toList();
    }

    @Override
    public Set<LocalDate> findExistingTradeDates(StockCode stockCode, LocalDate startDate, LocalDate endDate) {
        return Set.copyOf(jpaRepository.findExistingTradeDates(
                stockCode.value(),
                startDate,
                endDate
        ));
    }

    @Override
    @Transactional
    public int upsertAll(List<DailyMarketData> stockDataList) {
        if (stockDataList.isEmpty()) {
            return 0;
        }

        jdbcTemplate.batchUpdate(
                UPSERT_SQL,
                stockDataList,
                DAILY_MARKET_DATA_BATCH_SIZE,
                this::bind
        );
        return stockDataList.size();
    }

    @Override
    @Transactional
    public void upsert(DailyMarketData dailyMarketData) {
        upsertAll(List.of(dailyMarketData));
    }

    private List<String> findPriceFilteredTargets(BackfillTargetCriteria criteria) {
        return jpaRepository.findStockCodesWithAnyClosePriceGreaterThan(criteria.minClosePrice());
    }

    private void bind(PreparedStatement statement, DailyMarketData dailyData) throws SQLException {
        statement.setString(1, dailyData.stockCode().value());
        statement.setString(2, dailyData.stockName());
        statement.setObject(3, dailyData.tradeDate());
        statement.setBigDecimal(4, dailyData.closePrice());
        statement.setBigDecimal(5, dailyData.highPrice());
        statement.setBigDecimal(6, dailyData.lowPrice());
        statement.setBigDecimal(7, dailyData.turnoverVolume());
        statement.setBigDecimal(8, dailyData.turnoverRate());
    }
}
