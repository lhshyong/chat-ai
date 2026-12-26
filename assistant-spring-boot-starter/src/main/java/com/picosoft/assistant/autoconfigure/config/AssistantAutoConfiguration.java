package com.picosoft.assistant.autoconfigure.config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import javax.sql.DataSource;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;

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
import org.springframework.boot.autoconfigure.AutoConfigurationPackage;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.orm.jpa.SharedEntityManagerCreator;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.picosoft.assistant.autoconfigure.chat.controller.ChatController;
import com.picosoft.assistant.autoconfigure.chat.security.DefaultSessionIdResolver;
import com.picosoft.assistant.autoconfigure.chat.security.SessionIdResolver;
import com.picosoft.assistant.autoconfigure.model.OpenAiChatModelFactory;
import com.picosoft.assistant.autoconfigure.settings.controller.SettingsController;
import com.picosoft.assistant.autoconfigure.settings.entity.AssistantSettingEntity;
import com.picosoft.assistant.autoconfigure.settings.repository.AssistantSettingJpaRepository;
import com.picosoft.assistant.autoconfigure.settings.repository.JdbcAssistantSettingsStore;
import com.picosoft.assistant.autoconfigure.settings.repository.JpaAssistantSettingsStore;
import com.picosoft.assistant.autoconfigure.settings.service.EffectiveSettingsStore;
import com.picosoft.assistant.autoconfigure.tool.controller.ToolController;
import com.picosoft.assistant.core.chat.config.AssistantOptions;
import com.picosoft.assistant.core.chat.service.AssistantChatService;
import com.picosoft.assistant.core.chat.spi.ChatModelFactory;
import com.picosoft.assistant.core.confirmation.repository.InMemoryPendingConfirmationStore;
import com.picosoft.assistant.core.confirmation.repository.PendingConfirmationStore;
import com.picosoft.assistant.core.settings.repository.AssistantSettingsStore;
import com.picosoft.assistant.core.settings.repository.FileAssistantSettingsStore;
import com.picosoft.assistant.core.settings.repository.InMemoryAssistantSettingsStore;
import com.picosoft.assistant.core.settings.security.ApiKeyCipher;
import com.picosoft.assistant.core.tool.spi.AssistantToolProvider;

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
        if (type == AssistantProperties.StoreType.JPA) {
            throw new IllegalStateException(
                    "picosoft.assistant.settings.store=jpa needs spring-boot-starter-data-jpa and a DataSource");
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
            ObjectProvider<ToolCallbackProvider> toolCallbackProviders) {
        AssistantOptions options = new AssistantOptions(properties.getSystemPrompt(),
                properties.getCompactAfterTurns(), properties.getKeepTurns(), properties.getConfirmTools());
        return new AssistantChatService(modelFactory, settingsStore.asStore(), sessionService, () -> {
            List<ToolCallback> tools = new ArrayList<>();
            List<Object> toolObjects = toolProviders.orderedStream().map(Object.class::cast).toList();
            if (!toolObjects.isEmpty()) {
                tools.addAll(Arrays.asList(
                        MethodToolCallbackProvider.builder().toolObjects(toolObjects.toArray()).build().getToolCallbacks()));
            }
            toolCallbackProviders.orderedStream().forEach(p -> tools.addAll(Arrays.asList(p.getToolCallbacks())));
            return tools;
        }, pendingStore, options);
    }

    @Bean
    @ConditionalOnMissingBean
    SessionIdResolver assistantSessionIdResolver() {
        return new DefaultSessionIdResolver();
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    static class WebConfiguration {

        @Bean
        @ConditionalOnMissingBean
        ChatController assistantChatController(AssistantChatService chatService,
                SessionIdResolver sessionIdResolver) {
            return new ChatController(chatService, sessionIdResolver);
        }

        @Bean
        @ConditionalOnMissingBean
        SettingsController assistantSettingsController(AssistantChatService chatService,
                EffectiveSettingsStore settingsStore, AssistantProperties properties) {
            return new SettingsController(chatService, settingsStore, properties);
        }

        @Bean
        @ConditionalOnMissingBean
        ToolController assistantToolController(AssistantChatService chatService) {
            return new ToolController(chatService);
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

    /**
     * JPA settings store, used when {@code picosoft.assistant.settings.store=jpa}. Registers the
     * entity's package for entity scanning; an app that sets its own {@code @EntityScan} adds
     * {@code com.picosoft.assistant.autoconfigure.settings.entity} to it. The repository is built
     * here rather than through {@code @EnableJpaRepositories}, which would turn off the app's own
     * repository scanning.
     */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass({ EntityManagerFactory.class, JpaRepositoryFactory.class })
    @ConditionalOnProperty(prefix = "picosoft.assistant.settings", name = "store", havingValue = "jpa")
    @AutoConfigurationPackage(basePackageClasses = AssistantSettingEntity.class)
    static class JpaSettingsConfiguration {

        @Bean
        @ConditionalOnMissingBean(AssistantSettingsStore.class)
        AssistantSettingsStore assistantJpaSettingsStore(EntityManagerFactory entityManagerFactory,
                PlatformTransactionManager transactionManager, ApiKeyCipher cipher) {
            EntityManager entityManager = SharedEntityManagerCreator.createSharedEntityManager(entityManagerFactory);
            AssistantSettingJpaRepository repository = new JpaRepositoryFactory(entityManager)
                .getRepository(AssistantSettingJpaRepository.class);
            return new JpaAssistantSettingsStore(repository, entityManager,
                    new TransactionTemplate(transactionManager), cipher);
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
