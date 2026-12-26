package com.picosoft.assistant.core.confirmation.dto;

import java.time.Instant;

import org.springframework.ai.chat.model.ChatResponse;

/**
 * A paused turn. The reply is kept on the server and never taken from a request, because
 * whoever supplies the reply decides which tools run with which arguments.
 */
public record PendingConfirmation(String id, String sessionId, ChatResponse reply, Instant createdAt) {
}
