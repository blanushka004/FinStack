package com.finstack.event;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.finstack.transaction.TransactionStatus;
import com.finstack.transaction.TransactionType;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record TransactionEvent(
        UUID eventId,
        TransactionEventType eventType,
        OffsetDateTime occurredAt,
        UUID transactionId,
        UUID userId,
        UUID accountId,
        UUID categoryId,
        TransactionType transactionType,
        BigDecimal amount,
        String merchant,
        @JsonFormat(shape = JsonFormat.Shape.STRING, without = JsonFormat.Feature.ADJUST_DATES_TO_CONTEXT_TIME_ZONE)
        OffsetDateTime transactionTime,
        TransactionStatus status
) {
}
