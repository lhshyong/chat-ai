package com.picosoft.assistant.autoconfigure;

import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Configuration of the chat assistant, under {@code picosoft.assistant}. */
@ConfigurationProperties(prefix = "picosoft.assistant")
public class AssistantProperties {

    /** Whether the assistant is enabled. */
    private boolean enabled = true;

    /** Base path of the assistant's HTTP endpoints. */
    private String basePath = "/assistant";

    /** Default AI provider. Only {@code openai} (and OpenAI-compatible endpoints) for now. */
    private String provider = "openai";

    /** Default model. Blank uses the provider's default model. */
    private String model;

    /** Default base URL, for OpenAI-compatible endpoints. Blank uses the provider's own. */
    private String baseUrl;

    /**
     * Fallback API key, for example from an environment variable on a demo server. A key the
     * user saves in the settings takes precedence. Never sent to the browser.
     */
    private String apiKey;

    /**
     * Default reasoning effort for reasoning models: none, low, medium, high, xhigh or max,
     * as the model supports. Blank uses the model's default.
     */
    private String reasoningEffort;

    /**
     * Which OpenAI API to call: responses, chat-completions, or auto. Auto uses the
     * Responses API for OpenAI itself, which supports tools at any reasoning effort, and
     * Chat Completions when a base URL points at another OpenAI-compatible server.
     */
    private String api = "auto";

    /** Default system prompt. Blank uses a built-in prompt. */
    private String systemPrompt;

    /**
     * Names of tools whose calls need the user's approval, besides tools marked
     * {@code @Tool(requiresConfirmation = true)}. Use it for MCP tools, which cannot carry
     * the flag; give the names as the model sees them.
     */
    private List<String> confirmTools = new ArrayList<>();

    /** Compact a conversation once it holds this many turns. */
    private int compactAfterTurns = 40;

    /** How many recent turns compaction keeps. */
    private int keepTurns = 20;

    /** How long a tool call waits for the user's decision. */
    private Duration confirmationTimeout = Duration.ofMinutes(15);

    private final Settings settings = new Settings();

    private final Tools tools = new Tools();

    /** How tools learn who asked. */
    public static class Tools {

        /**
         * Put the asking user's Spring Security authentication in the SecurityContextHolder
         * while a tool runs, when Spring Security is on the classpath.
         */
        private boolean propagateSecurityContext = true;

        /**
         * Send the asking user's name to MCP tools, in the MCP request's metadata. The MCP
         * server should treat it as a hint from a trusted client, not as proof of login.
         */
        private boolean forwardUserToMcp = false;

        public boolean isPropagateSecurityContext() {
            return propagateSecurityContext;
        }

        public void setPropagateSecurityContext(boolean propagateSecurityContext) {
            this.propagateSecurityContext = propagateSecurityContext;
        }

        public boolean isForwardUserToMcp() {
            return forwardUserToMcp;
        }

        public void setForwardUserToMcp(boolean forwardUserToMcp) {
            this.forwardUserToMcp = forwardUserToMcp;
        }
    }

    public static class Settings {

        /** Where user settings are stored: auto (JDBC when a DataSource exists, else file), jdbc, file or memory. */
        private StoreType store = StoreType.AUTO;

        /** Settings file for the file store. */
        private Path file = Path.of(System.getProperty("user.home"), ".picosoft-assistant", "settings.properties");

        /**
         * Base64 AES-256 master key that encrypts the API key. When blank, a key file is used
         * (created on first start).
         */
        private String masterKey;

        /** Master key file, used when no master key is configured. Readable by its owner only. */
        private Path masterKeyFile = Path.of(System.getProperty("user.home"), ".picosoft-assistant", "master.key");

        /** Whether users may change the settings (API key, model, prompt) through the endpoint. */
        private boolean editable = true;

        public StoreType getStore() {
            return store;
        }

        public void setStore(StoreType store) {
            this.store = store;
        }

        public Path getFile() {
            return file;
        }

        public void setFile(Path file) {
            this.file = file;
        }

        public String getMasterKey() {
            return masterKey;
        }

        public void setMasterKey(String masterKey) {
            this.masterKey = masterKey;
        }

        public Path getMasterKeyFile() {
            return masterKeyFile;
        }

        public void setMasterKeyFile(Path masterKeyFile) {
            this.masterKeyFile = masterKeyFile;
        }

        public boolean isEditable() {
            return editable;
        }

        public void setEditable(boolean editable) {
            this.editable = editable;
        }
    }

    public enum StoreType {
        AUTO, JDBC, FILE, MEMORY
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getBasePath() {
        return basePath;
    }

    public void setBasePath(String basePath) {
        this.basePath = basePath;
    }

    public String getProvider() {
        return provider;
    }

    public void setProvider(String provider) {
        this.provider = provider;
    }

    public String getModel() {
        return model;
    }

    public void setModel(String model) {
        this.model = model;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public String getApiKey() {
        return apiKey;
    }

    public void setApiKey(String apiKey) {
        this.apiKey = apiKey;
    }

    public String getReasoningEffort() {
        return reasoningEffort;
    }

    public void setReasoningEffort(String reasoningEffort) {
        this.reasoningEffort = reasoningEffort;
    }

    public String getApi() {
        return api;
    }

    public void setApi(String api) {
        this.api = api;
    }

    public String getSystemPrompt() {
        return systemPrompt;
    }

    public void setSystemPrompt(String systemPrompt) {
        this.systemPrompt = systemPrompt;
    }

    public List<String> getConfirmTools() {
        return confirmTools;
    }

    public void setConfirmTools(List<String> confirmTools) {
        this.confirmTools = confirmTools;
    }

    public int getCompactAfterTurns() {
        return compactAfterTurns;
    }

    public void setCompactAfterTurns(int compactAfterTurns) {
        this.compactAfterTurns = compactAfterTurns;
    }

    public int getKeepTurns() {
        return keepTurns;
    }

    public void setKeepTurns(int keepTurns) {
        this.keepTurns = keepTurns;
    }

    public Duration getConfirmationTimeout() {
        return confirmationTimeout;
    }

    public void setConfirmationTimeout(Duration confirmationTimeout) {
        this.confirmationTimeout = confirmationTimeout;
    }

    public Tools getTools() {
        return tools;
    }

    public Settings getSettings() {
        return settings;
    }
}
