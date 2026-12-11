package com.finstack.bank;

import com.finstack.event.TransactionEvent;
import com.finstack.user.UserRepository;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.security.Principal;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@RestController
@ConditionalOnProperty(name = {"app.bank.sandbox-enabled", "app.kafka.enabled"}, havingValue = "true")
public class BankRealtimeUpdates {
    private final UserRepository users;
    private final ConcurrentHashMap<SseEmitter, UUID> subscribers = new ConcurrentHashMap<>();

    public BankRealtimeUpdates(UserRepository users) {
        this.users = users;
    }

    @GetMapping(value = "/api/v1/bank-sandbox/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<SseEmitter> subscribe(Principal principal) {
        UUID owner = users.findIdByNormalizedEmail(principal.getName())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        // Reconnect periodically to revalidate the session and recover missed events.
        var emitter = new SseEmitter(60_000L);
        emitter.onCompletion(() -> subscribers.remove(emitter));
        emitter.onTimeout(emitter::complete);
        emitter.onError(error -> subscribers.remove(emitter));
        // Register before sending the initial invalidation so commits during connect are covered.
        subscribers.put(emitter, owner);
        send(emitter, SseEmitter.event().name("bank-change").data("connected"));
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .header("X-Accel-Buffering", "no")
                .body(emitter);
    }

    // Each API replica has its own browser connections and must receive every new event.
    @KafkaListener(topics = "${app.kafka.transaction-topic}",
            groupId = "finstack-bank-live-#{T(java.util.UUID).randomUUID()}",
            properties = "auto.offset.reset=latest")
    public void accept(TransactionEvent event) {
        subscribers.forEach((emitter, owner) -> {
            if (owner.equals(event.userId())) {
                send(emitter, SseEmitter.event().name("bank-change").data("transaction"));
            }
        });
    }

    @Scheduled(fixedDelay = 15_000)
    public void heartbeat() {
        subscribers.keySet().forEach(emitter -> send(emitter, SseEmitter.event().comment("heartbeat")));
    }

    private void send(SseEmitter emitter, SseEmitter.SseEventBuilder event) {
        try {
            emitter.send(event);
        } catch (IOException | IllegalStateException disconnected) {
            subscribers.remove(emitter);
        }
    }
}
