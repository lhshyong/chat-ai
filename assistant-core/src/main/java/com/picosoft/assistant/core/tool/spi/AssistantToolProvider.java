package com.picosoft.assistant.core.tool.spi;

/**
 * Marker for beans that contribute tools to the assistant. Annotate the bean's methods
 * with Spring AI's {@link org.springframework.ai.tool.annotation.Tool @Tool}; set
 * {@code requiresConfirmation = true} on any tool that changes something, so the user
 * approves each call in the chat before it runs.
 *
 * <pre>{@code
 * @Component
 * class OrderTools implements AssistantToolProvider {
 *
 *     @Tool(description = "List open orders")
 *     List<Order> openOrders() { ... }
 *
 *     @Tool(description = "Cancel an order", requiresConfirmation = true)
 *     String cancelOrder(String orderId) { ... }
 * }
 * }</pre>
 */
public interface AssistantToolProvider {
}
