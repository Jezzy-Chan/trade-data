package com.example.tradedata.infrastructure.persistence.jpa.deadletter;

import org.springframework.data.jpa.repository.JpaRepository;

public interface SpringDataDirtyKLineJpaRepository extends JpaRepository<DirtyKLineJpaEntity, Long> {
}
