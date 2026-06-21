package com.example.tradedata.application.service;

public record CoordinatorRunSummary(
        int scannedTasks,
        int processedTasks,
        int succeededTasks,
        int failedTasks,
        int skippedTasks,
        int acceptedKLines,
        int rejectedKLines
) {
}
