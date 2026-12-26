package com.picosoft.assistant.demo;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;

import org.springframework.stereotype.Component;

/** A pretend broker account with fixed quotes. Nothing here touches a real market. */
@Component
public class DemoBroker {

    public record Position(String symbol, int quantity, BigDecimal averagePrice) {
    }

    public record Quote(String symbol, BigDecimal last, Instant at) {
    }

    public record Order(long id, String symbol, String side, int quantity, BigDecimal price, String status,
            Instant placedAt, String placedBy) {
    }

    public record AccountSummary(String accountId, String currency, BigDecimal cash, BigDecimal marketValue,
            BigDecimal netLiquidation) {
    }

    private static final Map<String, BigDecimal> PRICES = Map.of(
            "AAPL", new BigDecimal("227.40"),
            "MSFT", new BigDecimal("468.15"),
            "NVDA", new BigDecimal("141.80"),
            "MES", new BigDecimal("6123.25"),
            "SPY", new BigDecimal("612.30"));

    private final Map<String, Position> positions = new ConcurrentHashMap<>(Map.of(
            "AAPL", new Position("AAPL", 50, new BigDecimal("190.10")),
            "NVDA", new Position("NVDA", 120, new BigDecimal("98.55"))));
    private final List<Order> orders = new CopyOnWriteArrayList<>();
    private final AtomicLong orderIds = new AtomicLong(1000);
    private volatile BigDecimal cash = new BigDecimal("25000.00");

    public AccountSummary summary() {
        BigDecimal marketValue = positions.values()
            .stream()
            .map(p -> price(p.symbol()).multiply(BigDecimal.valueOf(p.quantity())))
            .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new AccountSummary("DU-DEMO-001", "USD", cash, marketValue, cash.add(marketValue));
    }

    public List<Position> positions() {
        return new ArrayList<>(positions.values());
    }

    public Quote quote(String symbol) {
        return new Quote(symbol.toUpperCase(), price(symbol), Instant.now());
    }

    public List<Order> orders() {
        return List.copyOf(orders);
    }

    public Order place(String symbol, String side, int quantity) {
        return place(symbol, side, quantity, "local");
    }

    public synchronized Order place(String symbol, String side, int quantity, String placedBy) {
        String sym = symbol.toUpperCase();
        String direction = side.toUpperCase();
        if (quantity <= 0) {
            throw new IllegalArgumentException("Quantity must be positive");
        }
        if (!direction.equals("BUY") && !direction.equals("SELL")) {
            throw new IllegalArgumentException("Side must be BUY or SELL");
        }
        BigDecimal price = price(sym);
        BigDecimal value = price.multiply(BigDecimal.valueOf(quantity));
        Position current = positions.get(sym);
        if (direction.equals("BUY")) {
            if (value.compareTo(cash) > 0) {
                throw new IllegalArgumentException("Not enough cash: need " + value + ", have " + cash);
            }
            cash = cash.subtract(value);
            int qty = (current == null ? 0 : current.quantity()) + quantity;
            BigDecimal cost = current == null ? value
                    : current.averagePrice().multiply(BigDecimal.valueOf(current.quantity())).add(value);
            positions.put(sym, new Position(sym, qty, cost.divide(BigDecimal.valueOf(qty), 2, RoundingMode.HALF_UP)));
        } else {
            if (current == null || current.quantity() < quantity) {
                throw new IllegalArgumentException("Not enough " + sym + " to sell");
            }
            cash = cash.add(value);
            int left = current.quantity() - quantity;
            if (left == 0) {
                positions.remove(sym);
            } else {
                positions.put(sym, new Position(sym, left, current.averagePrice()));
            }
        }
        Order order = new Order(orderIds.incrementAndGet(), sym, direction, quantity, price, "FILLED (simulated)",
                Instant.now(), placedBy);
        orders.add(order);
        return order;
    }

    private static BigDecimal price(String symbol) {
        BigDecimal price = PRICES.get(symbol.toUpperCase());
        if (price == null) {
            throw new IllegalArgumentException("Unknown symbol " + symbol + ". Known: " + PRICES.keySet());
        }
        return price;
    }
}
