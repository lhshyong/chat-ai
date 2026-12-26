package com.picosoft.assistant.autoconfigure;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import javax.sql.DataSource;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.session.DefaultSessionService;
import org.springframework.ai.session.InMemorySessionRepository;
import org.springframework.ai.session.SessionService;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.picosoft.assistant.core.chat.AssistantChatService;
import com.picosoft.assistant.core.chat.AssistantOptions;
import com.picosoft.assistant.core.chat.ChatModelFactory;
import com.picosoft.assistant.core.chat.InMemoryPendingConfirmationStore;
import com.picosoft.assistant.core.chat.PendingConfirmationStore;
import com.picosoft.assistant.core.settings.ApiKeyCipher;
import com.picosoft.assistant.core.settings.AssistantSettingsStore;
import com.picosoft.assistant.core.settings.FileAssistantSettingsStore;
import com.picosoft.assistant.core.settings.InMemoryAssistantSettingsStore;
import com.picosoft.assistant.core.tool.AssistantToolProvider;
import com.picosoft.assistant.core.tool.ToolCallScope;

/**
 * Adds the chat assistant to a Spring Boot web application.
 * <ul>
 * <li>Tools: every {@link AssistantToolProvider} bean's {@code @Tool} methods, plus every
 * {@link ToolCallbackProvider} bean (such as MCP client tools).</li>
 * <li>Memory: Spring AI sessions, in the host's database when Spring AI's JDBC session
 * repository is configured (a single DataSource), otherwise in memory.</li>
 * <li>Settings: bring-your-own API key, stored encrypted in the database or a file.</li>
 * </ul>
 */
@AutoConfiguration(afterName = {
        "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration",
        "org.springframework.ai.model.session.jdbc.autoconfigure.JdbcSessionRepositoryAutoConfiguration",
        "org.springframework.ai.model.session.autoconfigure.SessionServiceAutoConfiguration" })
@ConditionalOnClass(AssistantChatService.class)
@ConditionalOnProperty(prefix = "picosoft.assistant", name = "enabled", havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(AssistantProperties.class)
public class AssistantAutoConfiguration {

    private static final Logger log = LoggerFactory.getLogger(AssistantAutoConfiguration.class);

    @Bean
    @ConditionalOnMissingBean
    ChatModelFactory assistantChatModelFactory() {
        return new OpenAiChatModelFactory();
    }

    @Bean
    @ConditionalOnMissingBean(SessionService.class)
    SessionService assistantSessionService() {
        log.info("Assistant conversations are kept in memory. Add a DataSource to keep them in the database.");
        return DefaultSessionService.builder().sessionRepository(InMemorySessionRepository.builder().build()).build();
    }

    @Bean
    @ConditionalOnMissingBean
    PendingConfirmationStore assistantPendingConfirmationStore(AssistantProperties properties) {
        return new InMemoryPendingConfirmationStore(properties.getConfirmationTimeout());
    }

    @Bean
    @ConditionalOnMissingBean
    ApiKeyCipher assistantApiKeyCipher(AssistantProperties properties) {
        String masterKey = properties.getSettings().getMasterKey();
        if (masterKey != null && !masterKey.isBlank()) {
            return ApiKeyCipher.fromBase64(masterKey);
        }
        return ApiKeyCipher.fromKeyFile(properties.getSettings().getMasterKeyFile());
    }

    @Bean
    @ConditionalOnMissingBean(AssistantSettingsStore.class)
    AssistantSettingsStore assistantUserSettingsStore(AssistantProperties properties, ApiKeyCipher cipher,
            ObjectProvider<DataSource> dataSources) {
        AssistantProperties.StoreType type = properties.getSettings().getStore();
        DataSource dataSource = dataSources.getIfUnique();
        if (type == AssistantProperties.StoreType.MEMORY) {
            return new InMemoryAssistantSettingsStore();
        }
        if (type == AssistantProperties.StoreType.JDBC
                || (type == AssistantProperties.StoreType.AUTO && dataSource != null && jdbcPresent())) {
            if (dataSource == null) {
                throw new IllegalStateException("picosoft.assistant.settings.store=jdbc needs a single DataSource");
            }
            return JdbcSettings.store(dataSource, cipher);
        }
        return new FileAssistantSettingsStore(properties.getSettings().getFile(), cipher);
    }

    @Bean
    @ConditionalOnMissingBean
    EffectiveSettingsStore assistantSettingsStore(AssistantSettingsStore userStore, AssistantProperties properties) {
        return new EffectiveSettingsStore(userStore, properties);
    }

    @Bean
    @ConditionalOnMissingBean
    AssistantChatService assistantChatService(ChatModelFactory modelFactory, EffectiveSettingsStore settingsStore,
            SessionService sessionService, PendingConfirmationStore pendingStore, AssistantProperties properties,
            ObjectProvider<AssistantToolProvider> toolProviders,
            ObjectProvider<ToolCallbackProvider> toolCallbackProviders, ObjectProvider<ToolCallScope> scopes) {
        AssistantOptions options = new AssistantOptions(properties.getSystemPrompt(),
                properties.getCompactAfterTurns(), properties.getKeepTurns(), properties.getConfirmTools(),
                properties.getTools().isForwardUserToMcp());
        ToolCallScope scope = scopes.orderedStream().reduce(ToolCallScope::andThen).orElse(ToolCallScope.NONE);
        return new AssistantChatService(modelFactory, settingsStore.asStore(), sessionService, () -> {
            List<ToolCallback> tools = new ArrayList<>();
            List<Object> toolObjects = toolProviders.orderedStream().map(Object.class::cast).toList();
            if (!toolObjects.isEmpty()) {
                tools.addAll(Arrays.asList(
                        MethodToolCallbackProvider.builder().toolObjects(toolObjects.toArray()).build().getToolCallbacks()));
            }
            toolCallbackProviders.orderedStream().forEach(p -> tools.addAll(Arrays.asList(p.getToolCallbacks())));
            return tools;
        }, pendingStore, options, scope);
    }

    @Bean
    @ConditionalOnMissingBean
    SessionIdResolver assistantSessionIdResolver() {
        return new DefaultSessionIdResolver();
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = "org.springframework.security.core.context.SecurityContextHolder")
    @ConditionalOnProperty(prefix = "picosoft.assistant.tools", name = "propagate-security-context",
            havingValue = "true", matchIfMissing = true)
    static class SecurityConfiguration {

        @Bean
        @ConditionalOnMissingBean
        SecurityContextToolCallScope assistantSecurityContextToolCallScope() {
            return new SecurityContextToolCallScope();
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    static class WebConfiguration {

        @Bean
        @ConditionalOnMissingBean
        AssistantUserResolver assistantUserResolver() {
            return AssistantUserResolver.fromPrincipal();
        }

        @Bean
        @ConditionalOnMissingBean
        AssistantController assistantController(AssistantChatService chatService,
                EffectiveSettingsStore settingsStore, SessionIdResolver sessionIdResolver,
                AssistantUserResolver userResolver, AssistantProperties properties) {
            return new AssistantController(chatService, settingsStore, sessionIdResolver, userResolver, properties);
        }
    }

    private static boolean jdbcPresent() {
        return isPresent("org.springframework.jdbc.core.JdbcTemplate");
    }

    private static boolean isPresent(String className) {
        try {
            Class.forName(className, false, AssistantAutoConfiguration.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException ex) {
            return false;
        }
    }

    /** Keeps JDBC types out of the outer class, so the starter loads without spring-jdbc. */
    static final class JdbcSettings {

        static AssistantSettingsStore store(DataSource dataSource, ApiKeyCipher cipher) {
            return new JdbcAssistantSettingsStore(new JdbcTemplate(dataSource),
                    new TransactionTemplate(new DataSourceTransactionManager(dataSource)), cipher);
        }
    }
}
