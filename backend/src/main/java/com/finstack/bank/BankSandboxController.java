package com.finstack.bank;

import com.finstack.auth.ApiError;
import com.finstack.transaction.dto.TransactionResponse;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import org.springframework.web.server.ResponseStatusException;

import java.security.Principal;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/bank-sandbox")
@ConditionalOnProperty(name = "app.bank.sandbox-enabled", havingValue = "true")
public class BankSandboxController {
    private final BankSandbox sandbox;

    public BankSandboxController(BankSandbox sandbox) {
        this.sandbox = sandbox;
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<ApiError> reject(ResponseStatusException failure) {
        return ResponseEntity.status(failure.getStatusCode())
                .body(new ApiError("BANK_SANDBOX_REQUEST_REJECTED", failure.getReason(), Map.of()));
    }

    @GetMapping
    public BankSandbox.Snapshot snapshot(Principal user) {
        return sandbox.snapshot(user.getName());
    }

    @PostMapping("/connection")
    public ResponseEntity<Void> connect(Principal user) {
        sandbox.connect(user.getName());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/purchases/{requestId}")
    public TransactionResponse purchase(Principal user, @PathVariable UUID requestId) {
        return sandbox.simulatePurchase(user.getName(), requestId);
    }
}
