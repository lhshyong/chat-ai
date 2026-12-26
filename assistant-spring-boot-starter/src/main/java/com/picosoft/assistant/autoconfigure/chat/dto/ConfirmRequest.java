package com.picosoft.assistant.autoconfigure.chat.dto;

import java.util.List;

import com.picosoft.assistant.core.confirmation.dto.ToolDecision;

/**
 * Body of {@code POST /confirm}: the user's decisions on tool calls waiting for approval.
 */
public record ConfirmRequest(String conversationId, String pendingId, List<ToolDecision> decisions) {
}
