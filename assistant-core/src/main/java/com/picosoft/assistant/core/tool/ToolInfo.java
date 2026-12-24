package com.picosoft.assistant.core.tool;

/** A tool as shown to the user. */
public record ToolInfo(String name, String description, boolean requiresConfirmation) {
}
