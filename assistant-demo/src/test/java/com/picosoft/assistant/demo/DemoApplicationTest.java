package com.picosoft.assistant.demo;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.picosoft.assistant.core.tool.dto.ToolInfo;
import com.picosoft.assistant.core.chat.service.AssistantChatService;
import com.picosoft.assistant.demo.service.DemoBroker;

@SpringBootTest
class DemoApplicationTest {

    @TempDir
    static Path home;

    @DynamicPropertySource
    static void isolate(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> "jdbc:h2:mem:demo-test");
        registry.add("picosoft.assistant.settings.master-key-file", () -> home.resolve("master.key").toString());
    }

    @Autowired
    AssistantChatService chat;

    @Autowired
    DemoBroker broker;

    @Test
    void exposesDemoToolsAndOnlyOrdersNeedApproval() {
        assertThat(chat.tools()).extracting(ToolInfo::name)
            .containsExactlyInAnyOrder("getAccountSummary", "listPositions", "getQuote", "listOrders", "placeOrder");
        assertThat(chat.tools()).filteredOn(ToolInfo::requiresConfirmation)
            .extracting(ToolInfo::name)
            .containsExactly("placeOrder");
    }

    @Test
    void brokerSimulatesOrders() {
        var before = broker.summary().cash();
        var order = broker.place("MSFT", "buy", 2);
        assertThat(order.status()).contains("simulated");
        assertThat(broker.summary().cash()).isLessThan(before);
    }
}
