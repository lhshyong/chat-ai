package com.picosoft.assistant.server;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.picosoft.assistant.core.chat.service.AssistantChatService;

/** Starts without any host app running: MCP connections are made lazily. */
@SpringBootTest
class AssistantServerApplicationTest {

    @TempDir
    static Path home;

    @DynamicPropertySource
    static void isolate(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> "jdbc:h2:mem:server-test");
        registry.add("picosoft.assistant.settings.master-key-file", () -> home.resolve("master.key").toString());
        registry.add("spring.ai.mcp.client.streamable-http.connections.demo.url", () -> "http://127.0.0.1:1");
    }

    @Autowired
    AssistantChatService chat;

    @Test
    void startsWithoutHostApps() {
        assertThat(chat).isNotNull();
    }
}
