package com.picosoft.assistant.core.settings.dto;

/**
 * The assistant's runtime settings, edited by the user (bring-your-own API key).
 *
 * @param provider     the AI provider id, for example {@code openai}
 * @param model        the model name, for example {@code gpt-5-mini}
 * @param baseUrl      an optional base URL for OpenAI-compatible endpoints; blank for the provider default
 * @param apiKey       the API key in plain text; only ever held in memory, stored encrypted
 * @param systemPrompt    the system prompt; blank to use the configured default
 * @param reasoningEffort the reasoning effort for reasoning models, such as {@code none},
 *                        {@code low}, {@code medium} or {@code high}; blank for the model's default
 * @param api             which OpenAI API to call: {@code responses}, {@code chat-completions},
 *                        or blank for automatic (Responses for OpenAI itself, Chat Completions
 *                        for other OpenAI-compatible servers)
 */
public record AssistantSettings(String provider, String model, String baseUrl, String apiKey, String systemPrompt,
        String reasoningEffort, String api) {

    public static final String MASK = "********";

    public AssistantSettings {
        provider = blankToNull(provider);
        model = blankToNull(model);
        baseUrl = blankToNull(baseUrl);
        apiKey = blankToNull(apiKey);
        systemPrompt = blankToNull(systemPrompt);
        reasoningEffort = lower(blankToNull(reasoningEffort));
        api = lower(blankToNull(api));
    }

    public AssistantSettings(String provider, String model, String baseUrl, String apiKey, String systemPrompt) {
        this(provider, model, baseUrl, apiKey, systemPrompt, null, null);
    }

    public static AssistantSettings empty() {
        return new AssistantSettings(null, null, null, null, null);
    }

    public boolean hasApiKey() {
        return apiKey != null;
    }

    /**
     * Applies an update. A {@code null} field keeps the current value. For the API key an
     * empty string clears it, and the {@link #MASK} value keeps it, so a UI can send back
     * the masked value it was given without wiping the key.
     */
    public AssistantSettings merge(AssistantSettings update) {
        if (update == null) {
            return this;
        }
        return new AssistantSettings(
                update.provider != null ? update.provider : provider,
                update.model != null ? update.model : model,
                update.baseUrl != null ? update.baseUrl : baseUrl,
                apiKey, // handled by withApiKeyUpdate
                update.systemPrompt != null ? update.systemPrompt : systemPrompt,
                update.reasoningEffort != null ? update.reasoningEffort : reasoningEffort,
                update.api != null ? update.api : api);
    }

    /** See {@link #merge(AssistantSettings)} for the meaning of {@code null}, empty and masked values. */
    public AssistantSettings withApiKeyUpdate(String newKey) {
        if (newKey == null || MASK.equals(newKey)) {
            return this;
        }
        return new AssistantSettings(provider, model, baseUrl, newKey, systemPrompt, reasoningEffort, api);
    }

    /** The API key masked for display: never return {@link #apiKey()} to a client. */
    public String maskedApiKey() {
        if (apiKey == null) {
            return null;
        }
        String tail = apiKey.length() > 8 ? apiKey.substring(apiKey.length() - 4) : "";
        return tail.isEmpty() ? MASK : MASK + tail;
    }

    @Override
    public String toString() {
        return "AssistantSettings[provider=" + provider + ", model=" + model + ", baseUrl=" + baseUrl
                + ", reasoningEffort=" + reasoningEffort + ", api=" + api
                + ", apiKey=" + (apiKey == null ? "none" : "set") + "]";
    }

    private static String lower(String value) {
        return value == null ? null : value.toLowerCase(java.util.Locale.ROOT);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
