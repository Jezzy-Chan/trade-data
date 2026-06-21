package com.example.tradedata.infrastructure.persistence.jpa.deadletter;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import org.hibernate.annotations.CreationTimestamp;

@Entity
@Table(name = "market_data_dead_letter")
/*
 * DDL reference:
 *
 * CREATE TABLE market_data_dead_letter (
 *     id BIGSERIAL PRIMARY KEY,
 *     stock_code VARCHAR(20),
 *     trade_date VARCHAR(32),
 *     source VARCHAR(64),
 *     reason TEXT NOT NULL,
 *     raw_payload TEXT,
 *     received_at TIMESTAMP,
 *     created_at TIMESTAMP
 * );
 */
public class DirtyKLineJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "stock_code", length = 20)
    private String stockCode;

    @Column(name = "trade_date", length = 32)
    private String tradeDate;

    @Column(name = "source", length = 64)
    private String source;

    @Column(name = "reason", nullable = false)
    private String reason;

    @Column(name = "raw_payload")
    private String rawPayload;

    @Column(name = "received_at")
    private LocalDateTime receivedAt;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    protected DirtyKLineJpaEntity() {
    }

    public DirtyKLineJpaEntity(
            String stockCode,
            String tradeDate,
            String source,
            String reason,
            String rawPayload,
            LocalDateTime receivedAt
    ) {
        this.stockCode = stockCode;
        this.tradeDate = tradeDate;
        this.source = source;
        this.reason = reason;
        this.rawPayload = rawPayload;
        this.receivedAt = receivedAt;
    }
}
