package com.picosoft.assistant.core.chat.service;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;

import reactor.core.publisher.Flux;

/** A chat model whose replies are computed from the prompt, for tests. Streams text in two chunks. */
final class ScriptedChatModel implements ChatModel {

    final List<Prompt> prompts = new CopyOnWriteArrayList<>();
    private final Function<Prompt, AssistantMessage> script;

    ScriptedChatModel(Function<Prompt, AssistantMessage> script) {
        this.script = script;
    }

    static AssistantMessage text(String text) {
        return new AssistantMessage(text);
    }

    static AssistantMessage toolCall(String id, String name, String argumentsJson) {
        return AssistantMessage.builder()
            .content("")
            .toolCalls(List.of(new AssistantMessage.ToolCall(id, "function", name, argumentsJson)))
            .build();
    }

    @Override
    public ChatResponse call(Prompt prompt) {
        prompts.add(prompt);
        return new ChatResponse(List.of(new Generation(script.apply(prompt))));
    }

    @Override
    public Flux<ChatResponse> stream(Prompt prompt) {
        prompts.add(prompt);
        AssistantMessage message = script.apply(prompt);
        if (message.hasToolCalls()) {
            return Flux.just(new ChatResponse(List.of(new Generation(message))));
        }
        String text = message.getText();
        int half = text.length() / 2;
        return Flux.just(text.substring(0, half), text.substring(half))
            .map(part -> new ChatResponse(List.of(new Generation(new AssistantMessage(part)))));
    }

    @Override
    public ChatOptions getOptions() {
        return ToolCallingChatOptions.builder().build();
    }
}
