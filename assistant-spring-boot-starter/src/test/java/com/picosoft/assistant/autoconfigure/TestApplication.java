package com.picosoft.assistant.autoconfigure;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.stereotype.Component;

import com.picosoft.assistant.core.chat.ChatModelFactory;
import com.picosoft.assistant.core.tool.AssistantToolProvider;
import com.picosoft.assistant.core.tool.AssistantUser;

import reactor.core.publisher.Flux;

@SpringBootApplication
public class TestApplication {

    @Component
    static class OrderTools implements AssistantToolProvider {

        final AtomicInteger orders = new AtomicInteger();

        @Tool(description = "Get the account balance")
        String balance() {
            return "balance=1000";
        }

        @Tool(description = "Place an order", requiresConfirmation = true)
        String placeOrder(String symbol, ToolContext context) {
            orders.incrementAndGet();
            return "ordered " + symbol + " for " + AssistantUser.from(context).name() + " (security: "
                    + securityName() + ")";
        }

        @Tool(description = "Who is asking")
        String whoAmI(ToolContext context) {
            return "user=" + AssistantUser.from(context).name() + " security=" + securityName();
        }

        private static String securityName() {
            var auth = org.springframework.security.core.context.SecurityContextHolder.getContext()
                .getAuthentication();
            return auth == null ? "none" : auth.getName();
        }
    }

    /** A model that calls tools by keyword and echoes tool results. Uses the real factory's key check. */
    @Bean
    ChatModelFactory testChatModelFactory() {
        OpenAiChatModelFactory real = new OpenAiChatModelFactory();
        return settings -> {
            real.create(settings); // same configuration errors as production
            return new FakeModel();
        };
    }

    static final class FakeModel implements ChatModel {

        @Override
        public ChatResponse call(Prompt prompt) {
            return new ChatResponse(List.of(new Generation(reply(prompt))));
        }

        @Override
        public Flux<ChatResponse> stream(Prompt prompt) {
            return Flux.just(call(prompt));
        }

        @Override
        public ChatOptions getOptions() {
            return ToolCallingChatOptions.builder().build();
        }

        private static AssistantMessage reply(Prompt prompt) {
            List<Message> messages = prompt.getInstructions();
            Message last = messages.get(messages.size() - 1);
            if (last instanceof ToolResponseMessage results) {
                return new AssistantMessage("Result: " + results.getResponses().get(0).responseData());
            }
            if (last.getText().contains("who")) {
                return AssistantMessage.builder()
                    .content("")
                    .toolCalls(List.of(new AssistantMessage.ToolCall("call_2", "function", "whoAmI", "{}")))
                    .build();
            }
            if (last.getText().contains("buy")) {
                return AssistantMessage.builder()
                    .content("")
                    .toolCalls(List.of(new AssistantMessage.ToolCall("call_1", "function", "placeOrder",
                            "{\"symbol\":\"MES\"}")))
                    .build();
            }
            return new AssistantMessage("Hello from the fake model");
        }
    }
}
