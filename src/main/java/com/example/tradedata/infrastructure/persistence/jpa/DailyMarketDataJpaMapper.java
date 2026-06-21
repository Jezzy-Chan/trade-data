package com.example.tradedata.infrastructure.persistence.jpa;

import com.example.tradedata.domain.model.DailyMarketData;
import com.example.tradedata.domain.model.StockCode;

final class DailyMarketDataJpaMapper {

    private DailyMarketDataJpaMapper() {
    }

    static DailyMarketData toDomain(DailyMarketDataJpaEntity entity) {
        return new DailyMarketData(
                StockCode.of(entity.getStockCode()),
                entity.getStockName(),
                entity.getTradeDate(),
                entity.getClosePrice(),
                entity.getHighPrice(),
                entity.getLowPrice(),
                entity.getTurnoverVolume(),
                entity.getTurnoverRate()
        );
    }

    static DailyMarketDataJpaEntity toNewEntity(DailyMarketData dailyData) {
        return new DailyMarketDataJpaEntity(
                dailyData.stockCode().value(),
                dailyData.stockName(),
                dailyData.tradeDate(),
                dailyData.closePrice(),
                dailyData.highPrice(),
                dailyData.lowPrice(),
                dailyData.turnoverVolume(),
                dailyData.turnoverRate()
        );
    }

    static DailyMarketDataJpaEntity copyToEntity(
            DailyMarketData dailyData,
            DailyMarketDataJpaEntity entity
    ) {
        entity.setStockName(dailyData.stockName());
        entity.setClosePrice(dailyData.closePrice());
        entity.setHighPrice(dailyData.highPrice());
        entity.setLowPrice(dailyData.lowPrice());
        entity.setTurnoverVolume(dailyData.turnoverVolume());
        entity.setTurnoverRate(dailyData.turnoverRate());
        return entity;
    }
}
