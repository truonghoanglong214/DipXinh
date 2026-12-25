package com.dipxinh.support.internal.application.service;

import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Ensures side effects such as SSE event broadcasts only fire after the surrounding
 * database transaction commits, preventing phantom events on rollback or stale reads.
 */
final class AfterCommitSupport {

    private AfterCommitSupport() {}

    static void runAfterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }
}
