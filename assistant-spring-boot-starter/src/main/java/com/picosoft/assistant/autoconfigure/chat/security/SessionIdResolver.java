package com.picosoft.assistant.autoconfigure.chat.security;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Turns the conversation id the browser sends into the session id on the server. Declare
 * your own bean to tie conversations to your users differently.
 */
@FunctionalInterface
public interface SessionIdResolver {

    String resolve(HttpServletRequest request, String conversationId);
}
