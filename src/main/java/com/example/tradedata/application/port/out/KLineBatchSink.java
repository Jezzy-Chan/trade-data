package com.example.tradedata.application.port.out;

import com.example.tradedata.domain.model.StandardKLine;

public interface KLineBatchSink {

    void enqueue(StandardKLine kLine);
}
