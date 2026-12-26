package com.picosoft.assistant.core.confirmation.dto;

/**
 * The user's decision on one paused tool call.
 *
 * @param key     the call's key from {@link com.picosoft.assistant.core.tool.dto.ToolCallInfo#key()}
 * @param allow   whether the call may run
 * @param message for a denial, an optional note the model receives, such as a reason
 */
public record ToolDecision(String key, boolean allow, String message) {

    public static ToolDecision allow(String key) {
        return new ToolDecision(key, true, null);
    }

    public static ToolDecision deny(String key, String message) {
        return new ToolDecision(key, false, message);
    }
}
