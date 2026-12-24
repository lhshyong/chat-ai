package com.picosoft.assistant.autoconfigure;

import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;

import com.picosoft.assistant.core.chat.AssistantNotConfiguredException;
import com.picosoft.assistant.core.chat.ChatModelFactory;
import com.picosoft.assistant.core.settings.AssistantSettings;

/** Builds an OpenAI (or OpenAI-compatible) chat model from the user's settings. */
public class OpenAiChatModelFactory implements ChatModelFactory {

    @Override
    public ChatModel create(AssistantSettings settings) {
        String provider = settings.provider() == null ? "openai" : settings.provider();
        if (!"openai".equalsIgnoreCase(provider)) {
            throw new AssistantNotConfiguredException("The AI provider '" + provider + "' is not supported yet.");
        }
        if (!settings.hasApiKey()) {
            throw new AssistantNotConfiguredException("Add your OpenAI API key in the assistant settings to start.");
        }
        OpenAiChatOptions.Builder options = OpenAiChatOptions.builder().apiKey(settings.apiKey());
        if (settings.model() != null) {
            options.model(settings.model());
        }
        if (settings.baseUrl() != null) {
            options.baseUrl(settings.baseUrl());
        }
        return OpenAiChatModel.builder().options(options.build()).build();
    }
}
