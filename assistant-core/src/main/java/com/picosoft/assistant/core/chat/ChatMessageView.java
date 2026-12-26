package com.picosoft.assistant.core.chat;

/** A message of the conversation history, as shown in the chat. */
public record ChatMessageView(String role, String text) {
}
