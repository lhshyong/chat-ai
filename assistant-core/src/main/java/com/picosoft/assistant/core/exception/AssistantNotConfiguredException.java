package com.picosoft.assistant.core.exception;

/** The assistant cannot answer yet: no API key or model is set. The message is shown to the user. */
public class AssistantNotConfiguredException extends RuntimeException {

    public AssistantNotConfiguredException(String message) {
        super(message);
    }
}
