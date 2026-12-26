package com.picosoft.assistant.demo.tool;

import java.util.List;

import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import com.picosoft.assistant.core.tool.spi.AssistantToolProvider;
import com.picosoft.assistant.demo.service.DemoBroker;

/**
 * The demo's tools. Read-only tools run straight away; {@link #placeOrder} is marked
 * {@code requiresConfirmation}, so the chat asks the user to approve each order first.
 */
@Component
public class DemoTradingTools implements AssistantToolProvider {

    private final DemoBroker broker;

    public DemoTradingTools(DemoBroker broker) {
        this.broker = broker;
    }

    @Tool(description = "Get the demo account summary: cash, market value and net liquidation, in USD")
    public DemoBroker.AccountSummary getAccountSummary() {
        return broker.summary();
    }

    @Tool(description = "List the open positions with quantity and average price")
    public List<DemoBroker.Position> listPositions() {
        return broker.positions();
    }

    @Tool(description = "Get the last price of a symbol, such as AAPL, MSFT, NVDA, SPY or MES")
    public DemoBroker.Quote getQuote(@ToolParam(description = "Ticker symbol") String symbol) {
        return broker.quote(symbol);
    }

    @Tool(description = "List the orders placed in this demo session")
    public List<DemoBroker.Order> listOrders() {
        return broker.orders();
    }

    @Tool(description = "Place a market order in the demo account. The user must approve it first.",
            requiresConfirmation = true)
    public DemoBroker.Order placeOrder(@ToolParam(description = "Ticker symbol") String symbol,
            @ToolParam(description = "BUY or SELL") String side,
            @ToolParam(description = "Number of shares or contracts, more than zero") int quantity) {
        return broker.place(symbol, side, quantity);
    }
}
