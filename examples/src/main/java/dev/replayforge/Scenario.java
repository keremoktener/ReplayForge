package dev.replayforge;

import static dev.replayforge.Model.*;

import java.util.*;

public record Scenario(
    String name,
    String description,
    int orders,
    int amount,
    int stock,
    boolean idempotent,
    boolean decline,
    Policy policy) {
  public static final List<Consumer> SERVICES =
      List.of(
          new Consumer(
              "Order",
              "orders",
              List.of("InventoryReserved", "InventoryRejected", "PaymentFailed"),
              12),
          new Consumer("Payment", "payments", List.of("OrderCreated", "OrderCancelled"), 30),
          new Consumer("Inventory", "stock", List.of("PaymentCompleted"), 20),
          new Consumer("Shipping", "shipping", List.of("OrderConfirmed"), 35),
          new Consumer(
              "Notification",
              "alerts",
              List.of("ShipmentCreated", "OrderCancelled", "RefundIssued"),
              10));

  public Scenario {
    require(
        name != null && !name.isBlank() && name.length() <= 100,
        "Name must contain 1–100 characters");
    require(
        description != null && description.length() <= 1000, "Description is required (max 1000)");
    require(
        orders >= 1
            && orders <= 25
            && amount >= 1
            && amount <= 1000000
            && stock >= 0
            && stock <= 100000,
        "Use 1–25 orders, 1–1000000 cents and 0–100000 stock");
    require(
        policy != null
            && policy.partitions() <= 8
            && policy.retries() <= 10
            && policy.backoffMs() <= 60000
            && policy.jitterMs() <= 60000
            && policy.seed() >= -9007199254740991L
            && policy.seed() <= 9007199254740991L,
        "Invalid policy limits");
    var names = new HashSet<String>();
    for (var c : policy.consumers()) {
      require(
          names.add(c.name())
              && c.processingMs() <= 60000
              && c.group() != null
              && c.group().matches("[a-zA-Z0-9_-]{1,32}")
              && SERVICES.stream()
                  .anyMatch(s -> s.name().equals(c.name()) && s.events().containsAll(c.events()))
              && new HashSet<>(c.events()).size() == c.events().size(),
          "Invalid service, topic, group or timing");
    }
    require(
        names.size() == SERVICES.size() && policy.rules().size() <= 20,
        "Expected five services and at most 20 rules");
    for (var r : policy.rules()) {
      require(
          r.fault() != null
              && r.order() >= 0
              && r.order() <= orders
              && r.attempt() >= 0
              && r.attempt() <= policy.retries() + 2
              && r.delay() >= 0
              && r.delay() <= 60000
              && policy.consumers().stream()
                  .anyMatch(c -> c.name().equals(r.consumer()) && c.events().contains(r.event())),
          "Failure must target a subscribed service, valid order, attempt and delay");
    }
  }

  private static void require(boolean ok, String message) {
    if (!ok) throw new IllegalArgumentException(message);
  }

  public Broker build() {
    var b =
        new Broker(
            policy, new Commerce(idempotent, decline), Map.of("stock", stock), Commerce::check);
    for (int i = 1; i <= orders; i++) b.publish("Order", new Output("OrderCreated", i, amount), 0);
    return b;
  }

  private static Scenario demo(
      String name, String description, int orders, int stock, boolean safe, Rule... rules) {
    return new Scenario(
        name,
        description,
        orders,
        4900,
        stock,
        safe,
        false,
        new Policy(2, 2, 50, 0, 42, SERVICES, List.of(rules)));
  }

  public static List<Scenario> demos() {
    var crash = new Rule(Fault.CRASH_AFTER, "Payment", "OrderCreated", 1, 1, 80);
    return List.of(
        demo(
            "Successful order",
            "Follow a single charge through reservation, confirmation, shipment and notification.",
            1,
            10,
            true),
        demo(
            "Duplicate payment",
            "Payment crashes after charging. Redelivery charges order 1 twice and breaks a ledger"
                + " invariant.",
            1,
            10,
            false,
            crash),
        demo(
            "Idempotent payment",
            "The same crash with durable deduplication. Expect a retry, one charge and one"
                + " shipment.",
            1,
            10,
            true,
            crash),
        demo(
            "Inventory compensation",
            "Empty stock rejects the reservation. Expect cancellation and a full refund.",
            1,
            0,
            true),
        demo(
            "Partition skew",
            "Delay partition 0’s first payment. Order 2 overtakes order 1 while order 3 waits"
                + " behind it.",
            3,
            10,
            true,
            new Rule(Fault.DELAY, "Payment", "OrderCreated", 1, 1, 150)),
        demo(
            "Dead letter",
            "Payment fails on every attempt. Two retries exhaust the policy and move the message to"
                + " the DLQ.",
            1,
            10,
            true,
            new Rule(Fault.FAIL, "Payment", "OrderCreated", 1, 0, 0)));
  }
}
