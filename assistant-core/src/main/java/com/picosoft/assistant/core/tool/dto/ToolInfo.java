package com.picosoft.assistant.core.tool.dto;

/** A tool as shown to the user. */
public record ToolInfo(String name, String description, boolean requiresConfirmation) {
}
