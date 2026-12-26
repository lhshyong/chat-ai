package com.picosoft.assistant.autoconfigure.dto;

/**
 * Body of {@code POST /chat}: the user's message in a conversation.
 */
public record ChatRequest(String conversationId, String message) {
}
