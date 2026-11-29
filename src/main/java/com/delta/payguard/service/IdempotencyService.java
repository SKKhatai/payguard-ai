package com.delta.payguard.service;

import com.delta.payguard.dto.PaymentResponse;
import com.delta.payguard.exception.IdempotencyConflictException;
import com.delta.payguard.exception.IdempotencyPayloadMismatchException;
import com.delta.payguard.model.IdempotencyRecord;
import com.delta.payguard.model.IdempotencyStatus;
import com.delta.payguard.repository.IdempotencyRecordRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class IdempotencyService {

    private final IdempotencyRecordRepository repository;
    private final ObjectMapper objectMapper;

    public IdempotencyService(IdempotencyRecordRepository repository, ObjectMapper objectMapper) {
        this.repository = repository;
        this.objectMapper = objectMapper;
    }

    public String computePayloadHash(Object payload) {
        try {
            String json = objectMapper.writeValueAsString(payload);
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(json.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException | JsonProcessingException e) {
            throw new RuntimeException("Error computing payload hash", e);
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Optional<PaymentResponse> checkOrLock(String key, String requestHash) {
        Optional<IdempotencyRecord> existingOpt = repository.findById(key);

        if (existingOpt.isPresent()) {
            IdempotencyRecord record = existingOpt.get();

            // Check if key is reused with modified payload
            if (!record.getRequestHash().equals(requestHash)) {
                throw new IdempotencyPayloadMismatchException(
                        "Idempotency key '" + key + "' was previously used with a different request payload."
                );
            }

            // Check if currently executing in another thread
            if (record.getStatus() == IdempotencyStatus.IN_PROGRESS) {
                throw new IdempotencyConflictException(
                        "A request with idempotency key '" + key + "' is currently being processed."
                );
            }

            // Key was already completed: return cached response
            if (record.getStatus() == IdempotencyStatus.COMPLETED && record.getResponseBody() != null) {
                try {
                    PaymentResponse cached = objectMapper.readValue(record.getResponseBody(), PaymentResponse.class);
                    return Optional.of(cached.withReplayFlag(true));
                } catch (JsonProcessingException e) {
                    throw new RuntimeException("Failed to deserialize cached payment response", e);
                }
            }
        }

        // Key not found: attempt to acquire in-progress lock
        try {
            IdempotencyRecord newRecord = new IdempotencyRecord(key, requestHash, IdempotencyStatus.IN_PROGRESS);
            repository.saveAndFlush(newRecord);
            return Optional.empty();
        } catch (DataIntegrityViolationException ex) {
            // Concurrent race condition: another thread inserted the key right now
            throw new IdempotencyConflictException(
                    "Concurrent operation detected for idempotency key '" + key + "'."
            );
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markCompleted(String key, PaymentResponse response, int statusCode) {
        repository.findById(key).ifPresent(record -> {
            try {
                record.setStatus(IdempotencyStatus.COMPLETED);
                record.setStatusCode(statusCode);
                record.setResponseBody(objectMapper.writeValueAsString(response));
                repository.save(record);
            } catch (JsonProcessingException e) {
                throw new RuntimeException("Failed to serialize response for caching", e);
            }
        });
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markFailed(String key) {
        repository.findById(key).ifPresent(record -> {
            record.setStatus(IdempotencyStatus.FAILED);
            repository.save(record);
        });
    }
}
