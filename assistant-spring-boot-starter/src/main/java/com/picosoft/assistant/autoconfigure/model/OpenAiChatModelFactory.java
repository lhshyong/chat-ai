package com.picosoft.assistant.autoconfigure.model;

import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.responses.OpenAiResponsesChatModel;
import org.springframework.ai.openai.responses.OpenAiResponsesChatOptions;

import com.picosoft.assistant.core.chat.exception.AssistantNotConfiguredException;
import com.picosoft.assistant.core.chat.spi.ChatModelFactory;
import com.picosoft.assistant.core.settings.dto.AssistantSettings;

/**
 * Builds an OpenAI (or OpenAI-compatible) chat model from the user's settings.
 * <p>
 * OpenAI itself is called through the Responses API, which OpenAI recommends for function
 * calling: its newer reasoning models accept tools there at any reasoning effort, while
 * Chat Completions takes tools from GPT-6 Luna and Sol only at reasoning effort
 * {@code none}, and from some models not at all. Other OpenAI-compatible servers (a custom
 * base URL) mostly offer Chat Completions only, so they get that unless the settings say
 * otherwise.
 */
public class OpenAiChatModelFactory implements ChatModelFactory {

    public static final String RESPONSES = "responses";
    public static final String CHAT_COMPLETIONS = "chat-completions";

    @Override
    public ChatModel create(AssistantSettings settings) {
        String provider = settings.provider() == null ? "openai" : settings.provider();
        if (!"openai".equalsIgnoreCase(provider)) {
            throw new AssistantNotConfiguredException("The AI provider '" + provider + "' is not supported yet.");
        }
        if (!settings.hasApiKey()) {
            throw new AssistantNotConfiguredException("Add your OpenAI API key in the assistant settings to start.");
        }
        return RESPONSES.equals(api(settings)) ? responses(settings) : chatCompletions(settings);
    }

    /** The API the settings resolve to: {@link #RESPONSES} or {@link #CHAT_COMPLETIONS}. */
    public static String api(AssistantSettings settings) {
        String api = settings.api();
        if (api == null || api.equals("auto")) {
            return settings.baseUrl() == null ? RESPONSES : CHAT_COMPLETIONS;
        }
        if (api.equals(RESPONSES) || api.equals(CHAT_COMPLETIONS)) {
            return api;
        }
        throw new AssistantNotConfiguredException(
                "Unknown OpenAI API '" + api + "'. Use responses, chat-completions or auto.");
    }

    private static ChatModel responses(AssistantSettings settings) {
        OpenAiResponsesChatOptions.Builder options = OpenAiResponsesChatOptions.builder().apiKey(settings.apiKey());
        if (settings.model() != null) {
            options.model(settings.model());
        }
        if (settings.baseUrl() != null) {
            options.baseUrl(settings.baseUrl());
        }
        if (settings.reasoningEffort() != null) {
            options.reasoningEffort(settings.reasoningEffort());
        }
        return OpenAiResponsesChatModel.builder().options(options.build()).build();
    }

    private static ChatModel chatCompletions(AssistantSettings settings) {
        OpenAiChatOptions.Builder options = OpenAiChatOptions.builder().apiKey(settings.apiKey());
        if (settings.model() != null) {
            options.model(settings.model());
        }
        if (settings.baseUrl() != null) {
            options.baseUrl(settings.baseUrl());
        }
        if (settings.reasoningEffort() != null) {
            options.reasoningEffort(settings.reasoningEffort());
        }
        return OpenAiChatModel.builder().options(options.build()).build();
    }
}
