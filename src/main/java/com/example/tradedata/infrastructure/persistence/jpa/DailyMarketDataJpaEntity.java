package com.example.tradedata.infrastructure.persistence.jpa;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

@Entity
@Table(
        name = "daily_market_data",
        uniqueConstraints = {
                @UniqueConstraint(columnNames = {"stock_code", "trade_date"})
        }
)
/*
 * DDL reference:
 *
 * CREATE TABLE daily_market_data (
 *     id BIGSERIAL PRIMARY KEY,
 *     stock_code VARCHAR(20) NOT NULL,
 *     stock_name VARCHAR(50),
 *     trade_date DATE NOT NULL,
 *     close_price NUMERIC(10, 2),
 *     high_price NUMERIC(10, 2),
 *     low_price NUMERIC(10, 2),
 *     turnover_volume NUMERIC(15, 2),
 *     turnover_rate NUMERIC(10, 4),
 *     created_at TIMESTAMP,
 *     updated_at TIMESTAMP
 * );
 *
 * CREATE UNIQUE INDEX uk_daily_market_data_stock_code_trade_date
 *     ON daily_market_data (stock_code, trade_date);
 */
public class DailyMarketDataJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "stock_code", length = 20)
    private String stockCode;

    @Column(name = "stock_name", length = 50)
    private String stockName;

    @Column(name = "trade_date")
    private LocalDate tradeDate;

    @Column(name = "close_price", precision = 10, scale = 2)
    private BigDecimal closePrice;

    @Column(name = "high_price", precision = 10, scale = 2)
    private BigDecimal highPrice;

    @Column(name = "low_price", precision = 10, scale = 2)
    private BigDecimal lowPrice;

    @Column(name = "turnover_volume", precision = 15, scale = 2)
    private BigDecimal turnoverVolume;

    @Column(name = "turnover_rate", precision = 10, scale = 4)
    private BigDecimal turnoverRate;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    protected DailyMarketDataJpaEntity() {
    }

    public DailyMarketDataJpaEntity(
            String stockCode,
            String stockName,
            LocalDate tradeDate,
            BigDecimal closePrice,
            BigDecimal highPrice,
            BigDecimal lowPrice,
            BigDecimal turnoverVolume,
            BigDecimal turnoverRate
    ) {
        this.stockCode = stockCode;
        this.stockName = stockName;
        this.tradeDate = tradeDate;
        this.closePrice = closePrice;
        this.highPrice = highPrice;
        this.lowPrice = lowPrice;
        this.turnoverVolume = turnoverVolume;
        this.turnoverRate = turnoverRate;
    }

    public String getStockCode() {
        return stockCode;
    }

    public String getStockName() {
        return stockName;
    }

    public void setStockName(String stockName) {
        this.stockName = stockName;
    }

    public LocalDate getTradeDate() {
        return tradeDate;
    }

    public BigDecimal getClosePrice() {
        return closePrice;
    }

    public void setClosePrice(BigDecimal closePrice) {
        this.closePrice = closePrice;
    }

    public BigDecimal getHighPrice() {
        return highPrice;
    }

    public void setHighPrice(BigDecimal highPrice) {
        this.highPrice = highPrice;
    }

    public BigDecimal getLowPrice() {
        return lowPrice;
    }

    public void setLowPrice(BigDecimal lowPrice) {
        this.lowPrice = lowPrice;
    }

    public BigDecimal getTurnoverVolume() {
        return turnoverVolume;
    }

    public void setTurnoverVolume(BigDecimal turnoverVolume) {
        this.turnoverVolume = turnoverVolume;
    }

    public BigDecimal getTurnoverRate() {
        return turnoverRate;
    }

    public void setTurnoverRate(BigDecimal turnoverRate) {
        this.turnoverRate = turnoverRate;
    }
}
