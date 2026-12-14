package dev.replayforge;

import java.util.*;
import static dev.replayforge.Model.*;

record Commerce(boolean idempotent,boolean decline) implements Handler {
    public Result process(String consumer, Message m, Map<String,Integer> s, Map<String,Integer> memory) {
        String k="order."+m.order()+".";
        memory.merge("deliveries",1,Integer::sum);
        boolean buggy=!idempotent && m.event().equals("OrderCreated");
        if (!buggy && s.putIfAbsent(k+"seen."+consumer+"."+m.event(),1)!=null) return Result.ack();
        String event=switch (m.event()) {
            case "OrderCreated" -> {
                if (decline) yield "PaymentFailed";
                s.merge(k+"charged",m.amount(),Integer::sum);
                yield "PaymentCompleted";
            }
            case "PaymentCompleted" -> {
                if (s.get("stock")==0) yield "InventoryRejected";
                s.merge("stock",-1,Integer::sum);
                s.merge(k+"reserved",1,Integer::sum);
                yield "InventoryReserved";
            }
            case "InventoryReserved" -> {
                s.put(k+"confirmed",1);
                yield "OrderConfirmed";
            }
            case "InventoryRejected","PaymentFailed" -> {
                s.put(k+"cancelled",1);
                yield "OrderCancelled";
            }
            case "OrderConfirmed" -> {
                s.put(k+"shipped",1);
                yield "ShipmentCreated";
            }
            case "OrderCancelled" -> {
                if (consumer.equals("Notification")) {
                    s.put(k+"cancelNotice",1);
                    yield null;
                }
                if (!s.containsKey(k+"charged")) yield null;
                s.merge(k+"refunded",m.amount(),Integer::sum);
                yield "RefundIssued";
            }
            case "ShipmentCreated","RefundIssued" -> {
                s.merge(k+"notifications",1,Integer::sum);
                yield null;
            }
            default -> throw new IllegalArgumentException("Unknown topic");
        };
        return event==null?Result.ack():Result.ack(new Output(event,m.order(),m.amount()));
    }

    static List<Violation> check(Message m,Map<String,Integer> s) {
        var failures=new ArrayList<Violation>();
        String k="order."+m.order()+".";
        int paid=s.getOrDefault(k+"charged",0), refund=s.getOrDefault(k+"refunded",0);
        int reservations=s.getOrDefault(k+"reserved",0);
        boolean shipped=s.containsKey(k+"shipped");
        String id="Order #"+m.order();
        if (paid>m.amount()) failures.add(new Violation(id,"At most one charge of "+m.amount(),"Charged "+paid));
        if (refund>paid) failures.add(new Violation(id,"Refund ≤ "+paid,"Refunded "+refund));
        if (s.get("stock")<0) failures.add(new Violation("Inventory","Stock ≥ 0","Stock "+s.get("stock")));
        if (shipped && paid==0) failures.add(new Violation(id,"Payment before shipment","Shipped unpaid"));
        if (shipped && s.containsKey(k+"cancelled")) failures.add(new Violation(id,"No cancelled shipment","Cancelled and shipped"));
        if (reservations>1) failures.add(new Violation(id,"One reservation","Reserved "+reservations));
        return List.copyOf(failures);
    }
}
