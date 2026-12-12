package com.payguard.dto;

public record WebhookResponse(
        String eventId,
        String eventType,
        String status
) {
}
