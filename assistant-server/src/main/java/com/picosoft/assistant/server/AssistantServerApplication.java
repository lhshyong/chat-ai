package com.picosoft.assistant.server;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * The assistant as its own process. Its tools come from host applications over MCP
 * (configured under {@code spring.ai.mcp.client}); the starter picks them up as
 * {@code ToolCallbackProvider} beans. Start assistant-demo first, then open
 * http://localhost:8090.
 */
@SpringBootApplication
public class AssistantServerApplication {

    public static void main(String[] args) {
        SpringApplication.run(AssistantServerApplication.class, args);
    }
}
