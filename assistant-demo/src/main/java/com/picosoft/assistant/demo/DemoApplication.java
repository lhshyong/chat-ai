package com.picosoft.assistant.demo;

import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

import com.picosoft.assistant.demo.tool.DemoTradingTools;

/**
 * A host app with the assistant embedded. Open http://localhost:8080, click "Ask AI",
 * enter an OpenAI API key under Settings, and ask about the demo account.
 */
@SpringBootApplication
public class DemoApplication {

    public static void main(String[] args) {
        SpringApplication.run(DemoApplication.class, args);
    }

    /**
     * Publishes the same tools over MCP at /mcp, for the standalone assistant-server. The
     * embedded assistant finds the tools through {@link DemoTradingTools} already; the
     * duplicate names are merged.
     */
    @Bean
    ToolCallbackProvider demoMcpTools(DemoTradingTools tools) {
        return MethodToolCallbackProvider.builder().toolObjects(tools).build();
    }
}
