package com.picosoft.assistant.autoconfigure.settings.dto;

/**
 * Response of {@code GET /settings}. The API key is masked.
 */
public record SettingsView(String provider, String model, String baseUrl, String apiKey, boolean hasApiKey, String systemPrompt, String defaultSystemPrompt, String reasoningEffort, String api, boolean editable) {
}
