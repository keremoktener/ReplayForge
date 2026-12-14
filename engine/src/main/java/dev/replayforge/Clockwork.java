package dev.replayforge;

import java.util.Comparator;
import java.util.PriorityQueue;
import java.util.function.Consumer;

/** Single-owner virtual scheduler. A callback represents one atomic operation. */
public final class Clockwork<T> {
    private record Entry<T>(long at, long ticket, T value) {}
    private final PriorityQueue<Entry<T>> queue = new PriorityQueue<>(
        Comparator.comparingLong(Entry<T>::at).thenComparingLong(Entry::ticket));
    private long time, ticket;
    private boolean running;

    public long now() { return time; }
    public boolean empty() { return queue.isEmpty(); }
    public void schedule(long delay, T value) {
        if (delay < 0) throw new IllegalArgumentException("Negative delay");
        queue.add(new Entry<>(Math.addExact(time, delay), ticket++, value));
    }
    public void start() { running = true; }
    public void pause() { running = false; }
    public boolean tick(Consumer<T> action) { return running && step(action); }
    public boolean step(Consumer<T> action) {
        var entry = queue.poll();
        if (entry == null) return false;
        time = entry.at();
        action.accept(entry.value());
        return true;
    }
    public void reset() {
        pause();
        queue.clear();
        time = ticket = 0;
    }
}
