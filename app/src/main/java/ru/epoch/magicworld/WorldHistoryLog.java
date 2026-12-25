package ru.epoch.magicworld;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Bounded event history; prevents an unbounded log from growing with simulation time. */
public final class WorldHistoryLog {
    public enum Type { BIRTH, DEATH, WILDLIFE_BIRTH, WILDLIFE_DEATH, PREGNANCY_STARTED, PREGNANCY_LOST, PROFESSION_ACQUIRED, PROFESSION_INHERITED, PREDATION, PREDATOR_DEATH, RESOURCE_FOUND, RESOURCE_HARVESTED, RESOURCE_DEPLETED, RESOURCE_REGENERATED, SOCIAL_BOND, SOCIAL_CONFLICT, DANGER_AVOIDED, SETTLEMENT }
    public static final class Event {
        public final long worldTimeSeconds;
        public final Type type;
        public final long subjectId;
        public final long relatedId;
        public final String detail;
        Event(long time, Type type, long subject, long related, String detail) {
            worldTimeSeconds = time;
            this.type = type;
            subjectId = subject;
            relatedId = related;
            this.detail = detail == null ? "" : detail;
        }
    }

    private final int capacity;
    private final ArrayDeque<Event> events = new ArrayDeque<>();

    public WorldHistoryLog(int capacity) {
        this.capacity = Math.max(32, capacity);
    }

    public void add(long time, Type type, long subject, long related, String detail) {
        if (type == null) return;
        while (events.size() >= capacity) events.removeFirst();
        events.addLast(new Event(Math.max(0L, time), type, subject, related, detail));
    }

    public List<Event> snapshot() {
        return Collections.unmodifiableList(new ArrayList<>(events));
    }

    public int size() { return events.size(); }
}
