package com.finstack.bank;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@EnableScheduling
@ConditionalOnProperty(name = "app.bank.sandbox-enabled", havingValue = "true")
class BankSandboxWorker {
    private static final Logger log = LoggerFactory.getLogger(BankSandboxWorker.class);
    private final BankSandbox sandbox;

    BankSandboxWorker(BankSandbox sandbox) {
        this.sandbox = sandbox;
    }

    @Scheduled(fixedDelay = 1000, scheduler = "bankSandboxScheduler")
    void processDuePurchases() {
        for (var purchase : sandbox.duePurchases()) {
            try {
                sandbox.postIfDue(purchase);
            } catch (RuntimeException failure) {
                log.warn("Sandbox purchase {} could not post", purchase.requestId(), failure);
                try {
                    sandbox.defer(purchase);
                } catch (RuntimeException retryFailure) {
                    log.warn("Could not save retry timing for sandbox purchase {}", purchase.requestId(), retryFailure);
                }
            }
        }
    }

    @org.springframework.context.annotation.Bean(destroyMethod = "shutdown", defaultCandidate = false)
    static java.util.concurrent.ScheduledExecutorService bankSandboxScheduler() {
        return java.util.concurrent.Executors.newSingleThreadScheduledExecutor();
    }
}
