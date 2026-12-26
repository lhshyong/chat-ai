package com.picosoft.assistant.autoconfigure.config;

import java.util.Map;

import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

/**
 * Lowest-precedence defaults: Spring AI's session tables ({@code AI_SESSION*}) are created
 * in the host database on start, for file databases too, not only embedded ones. The
 * scripts are safe to re-run. Any value the application sets wins.
 */
public class AssistantEnvironmentPostProcessor implements EnvironmentPostProcessor {

    static final String SOURCE = "picosoftAssistantDefaults";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        if (!environment.getPropertySources().contains(SOURCE)) {
            environment.getPropertySources().addLast(new MapPropertySource(SOURCE,
                    Map.of("spring.ai.session.repository.jdbc.initialize-schema", "always")));
        }
    }
}
