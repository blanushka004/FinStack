package com.finstack.event;

import org.apache.kafka.common.TopicPartition;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.util.backoff.FixedBackOff;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(prefix = "app.kafka", name = "enabled", havingValue = "true")
public class KafkaEventConfiguration {
    private static final String DEAD_LETTER_SUFFIX = ".DLT";

    @Bean
    KafkaAdmin.NewTopics transactionTopics(KafkaProperties properties) {
        return new KafkaAdmin.NewTopics(
                TopicBuilder.name(properties.transactionTopic()).build(),
                TopicBuilder.name(properties.transactionTopic() + DEAD_LETTER_SUFFIX).build());
    }

    @Bean
    DefaultErrorHandler transactionKafkaErrorHandler(KafkaTemplate<Object, Object> kafka) {
        var recoverer = new DeadLetterPublishingRecoverer(kafka, (record, failure) ->
                new TopicPartition(record.topic() + DEAD_LETTER_SUFFIX, record.partition()));
        recoverer.setFailIfSendResultIsError(true);
        return new DefaultErrorHandler(recoverer, new FixedBackOff(1000L, 3L));
    }
}
