package com.picosoft.assistant.core.tool.dto;

/**
 * A tool call the model asked for, awaiting the user's decision.
 *
 * @param key       the key the decision must name (usually the call id)
 * @param name      the tool name
 * @param arguments the call's arguments as JSON
 */
public record ToolCallInfo(String key, String name, String arguments) {
}
