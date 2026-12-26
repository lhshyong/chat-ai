package com.picosoft.assistant.core.chat.dto;

import java.util.List;

import com.picosoft.assistant.core.tool.dto.ToolCallInfo;

/** What the chat stream sends to the UI, one event at a time. */
public sealed interface AssistantEvent {

    /** The event name on the wire, for example the SSE {@code event:} field. */
    String type();

    /** A piece of the assistant's reply text. */
    record Text(String text) implements AssistantEvent {
        @Override
        public String type() {
            return "text";
        }
    }

    /** The model wants to call tools that need the user's approval. The turn is paused. */
    record ConfirmationRequired(String pendingId, List<ToolCallInfo> calls) implements AssistantEvent {
        @Override
        public String type() {
            return "confirmation";
        }
    }

    /** A tool call the user decided on. */
    record ToolDecided(String key, String name, boolean allowed) implements AssistantEvent {
        @Override
        public String type() {
            return "tool";
        }
    }

    /** The turn ended. */
    record Done(String sessionId) implements AssistantEvent {
        @Override
        public String type() {
            return "done";
        }
    }

    /** The turn failed. The message is safe to show to the user. */
    record Error(String message) implements AssistantEvent {
        @Override
        public String type() {
            return "error";
        }
    }
}
