package com.picosoft.assistant.autoconfigure.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.responses.OpenAiResponsesChatModel;

import com.picosoft.assistant.core.chat.exception.AssistantNotConfiguredException;
import com.picosoft.assistant.core.settings.dto.AssistantSettings;

class OpenAiChatModelFactoryTest {

    private final OpenAiChatModelFactory factory = new OpenAiChatModelFactory();

    private static AssistantSettings settings(String baseUrl, String effort, String api) {
        return new AssistantSettings("openai", "gpt-6-luna", baseUrl, "sk-test", null, effort, api);
    }

    @Test
    void openAiItselfUsesTheResponsesApiWithTheReasoningEffort() {
        var model = factory.create(settings(null, "medium", null));

        assertThat(model).isInstanceOf(OpenAiResponsesChatModel.class);
        assertThat(((OpenAiResponsesChatModel) model).getOptions().getReasoningEffort()).isEqualTo("medium");
    }

    @Test
    void otherCompatibleServersUseChatCompletions() {
        var model = factory.create(settings("http://localhost:11434/v1", "none", "auto"));

        assertThat(model).isInstanceOf(OpenAiChatModel.class);
        assertThat(((OpenAiChatModel) model).getOptions().getReasoningEffort()).isEqualTo("none");
    }

    @Test
    void apiCanBeChosenExplicitly() {
        assertThat(factory.create(settings(null, null, "chat-completions"))).isInstanceOf(OpenAiChatModel.class);
        assertThat(factory.create(settings("http://proxy.local/v1", null, "Responses")))
            .isInstanceOf(OpenAiResponsesChatModel.class);
    }

    @Test
    void rejectsAnUnknownApi() {
        assertThatThrownBy(() -> factory.create(settings(null, null, "assistants")))
            .isInstanceOf(AssistantNotConfiguredException.class)
            .hasMessageContaining("responses, chat-completions or auto");
    }
}
