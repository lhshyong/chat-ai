package com.picosoft.assistant.core.chat.spi;

import org.springframework.ai.chat.model.ChatModel;

import com.picosoft.assistant.core.settings.dto.AssistantSettings;
import com.picosoft.assistant.core.chat.exception.AssistantNotConfiguredException;

/**
 * Builds the chat model from the user's settings. The model is rebuilt whenever the
 * settings change, which is how a bring-your-own API key takes effect without a restart.
 */
@FunctionalInterface
public interface ChatModelFactory {

    /**
     * @throws AssistantNotConfiguredException when the settings lack what the provider needs, such as an API key
     */
    ChatModel create(AssistantSettings settings);
}
