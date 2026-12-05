package com.finstack.fraud;

import com.finstack.event.TransactionEvent;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(prefix = "app.kafka", name = "enabled", havingValue = "true")
public class FraudKafkaConsumer {
    private final FraudDetectionService fraudDetection;

    public FraudKafkaConsumer(FraudDetectionService fraudDetection) {
        this.fraudDetection = fraudDetection;
    }

    @KafkaListener(topics = "${app.kafka.transaction-topic}", groupId = "${app.kafka.fraud-group:finstack-fraud}")
    public void consume(TransactionEvent event) {
        fraudDetection.assess(event);
    }
}
