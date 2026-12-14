package dev.replayforge;

import java.util.*;
import static dev.replayforge.Model.*;

record Replay(List<Operation> actual, Long mismatch, Operation expected, Operation observed) {
    static Replay verify(Broker fresh,List<Operation> recorded,boolean complete) {
        var trace=new ArrayList<Operation>();
        for (var expected:recorded) {
            var actual=fresh.step();
            if (actual!=null) trace.add(actual);
            if (!expected.equals(actual))
                return new Replay(trace,(long)trace.size()+(actual==null?1:0),expected,actual);
        }
        if (complete && !fresh.done()) {
            var extra=fresh.step();
            trace.add(extra);
            return new Replay(trace,extra.sequence(),null,extra);
        }
        return new Replay(trace,null,null,null);
    }
}
