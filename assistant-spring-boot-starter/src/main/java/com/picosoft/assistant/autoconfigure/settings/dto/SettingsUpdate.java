package com.picosoft.assistant.autoconfigure.settings.dto;

/**
 * Body of {@code PUT /settings}. A masked API key keeps the stored one, and an empty one clears it.
 */
public record SettingsUpdate(String provider, String model, String baseUrl, String apiKey, String systemPrompt, String reasoningEffort, String api) {
}
