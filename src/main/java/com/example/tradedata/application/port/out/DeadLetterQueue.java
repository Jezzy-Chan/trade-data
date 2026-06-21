package com.example.tradedata.application.port.out;

import com.example.tradedata.domain.model.DirtyKLineRecord;

public interface DeadLetterQueue {

    void publish(DirtyKLineRecord dirtyRecord);
}
