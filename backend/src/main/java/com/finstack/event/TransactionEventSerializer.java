package com.finstack.event;

import com.fasterxml.jackson.databind.SerializationFeature;
import org.springframework.kafka.support.JacksonUtils;
import org.springframework.kafka.support.serializer.JsonSerializer;

public class TransactionEventSerializer extends JsonSerializer<Object> {
    public TransactionEventSerializer() {
        super(JacksonUtils.enhancedObjectMapper().disable(SerializationFeature.WRITE_DATES_WITH_CONTEXT_TIME_ZONE));
    }

    @Override
    public byte[] serialize(String topic, Object value) {
        // Preserve malformed source bytes when the consumer sends a record to the dead-letter topic.
        return value instanceof byte[] bytes ? bytes : super.serialize(topic, value);
    }
}
