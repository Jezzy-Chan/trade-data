package com.example.tradedata.infrastructure.persistence.jpa.deadletter;

import com.example.tradedata.application.port.out.DeadLetterQueue;
import com.example.tradedata.domain.model.DirtyKLineRecord;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JpaDeadLetterQueue implements DeadLetterQueue {

    private final SpringDataDirtyKLineJpaRepository repository;

    public JpaDeadLetterQueue(SpringDataDirtyKLineJpaRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional
    public void publish(DirtyKLineRecord dirtyRecord) {
        repository.save(new DirtyKLineJpaEntity(
                dirtyRecord.stockCode(),
                dirtyRecord.tradeDate(),
                dirtyRecord.source(),
                dirtyRecord.reason(),
                dirtyRecord.rawPayload(),
                dirtyRecord.receivedAt()
        ));
    }
}
