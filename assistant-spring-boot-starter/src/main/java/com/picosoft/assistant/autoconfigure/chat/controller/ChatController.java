package com.picosoft.assistant.autoconfigure.chat.controller;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.picosoft.assistant.autoconfigure.chat.dto.ChatRequest;
import com.picosoft.assistant.autoconfigure.chat.dto.ConfirmRequest;
import com.picosoft.assistant.autoconfigure.chat.security.SessionIdResolver;
import com.picosoft.assistant.core.chat.dto.AssistantEvent;
import com.picosoft.assistant.core.chat.dto.ChatMessageView;
import com.picosoft.assistant.core.chat.service.AssistantChatService;

import reactor.core.publisher.Flux;

/**
 * Chat endpoints: send a message, answer a tool confirmation, read or clear the history.
 * Replies stream as server-sent events; each event's name is its {@link AssistantEvent#type()}.
 * <p>
 * Protect {@code ${picosoft.assistant.base-path}/**} with the host application's security,
 * like any other endpoint that reads the user's data.
 */
@RestController
@RequestMapping("${picosoft.assistant.base-path:/assistant}")
public class ChatController {

    private final AssistantChatService chatService;
    private final SessionIdResolver sessionIdResolver;

    public ChatController(AssistantChatService chatService, SessionIdResolver sessionIdResolver) {
        this.chatService = chatService;
        this.sessionIdResolver = sessionIdResolver;
    }

    @PostMapping(path = "/chat", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<AssistantEvent>> chat(@RequestBody ChatRequest body, HttpServletRequest request) {
        String sessionId = sessionIdResolver.resolve(request, body.conversationId());
        return toSse(chatService.chat(sessionId, body.message()));
    }

    @PostMapping(path = "/confirm", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<AssistantEvent>> confirm(@RequestBody ConfirmRequest body,
            HttpServletRequest request) {
        String sessionId = sessionIdResolver.resolve(request, body.conversationId());
        return toSse(chatService.confirm(sessionId, body.pendingId(), body.decisions()));
    }

    @GetMapping("/history")
    public List<ChatMessageView> history(@RequestParam String conversationId, HttpServletRequest request) {
        return chatService.history(sessionIdResolver.resolve(request, conversationId));
    }

    @DeleteMapping("/history")
    public ResponseEntity<Void> clear(@RequestParam String conversationId, HttpServletRequest request) {
        chatService.clear(sessionIdResolver.resolve(request, conversationId));
        return ResponseEntity.noContent().build();
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<String> badRequest(IllegalArgumentException ex) {
        return ResponseEntity.badRequest().body(ex.getMessage());
    }

    private static Flux<ServerSentEvent<AssistantEvent>> toSse(Flux<AssistantEvent> events) {
        return events.map(e -> ServerSentEvent.<AssistantEvent>builder(e).event(e.type()).build());
    }
}
