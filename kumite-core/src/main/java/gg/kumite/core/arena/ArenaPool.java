package gg.kumite.core.arena;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Bookkeeping and allocation policy of the arena slots. Knows nothing about worlds: the platform performs the
 * block work and reports back through the {@code mark…} methods.
 *
 * <p>Allocation prefers, in this order: a ready slot of the same template (instant), an empty slot, a new slot,
 * and finally the least recently used ready slot of another template (cleared and rebuilt).
 */
public final class ArenaPool {

    /** Life cycle of a slot. */
    public enum State {
        /** Contains nothing, or leftovers of an old template that must be cleared first. */
        EMPTY,
        /** A template is being copied in. */
        BUILDING,
        /** Exact copy of its template, waiting for a match. */
        READY,
        /** A match (or an admin test) is running. */
        IN_USE,
        /** Being restored after use. */
        RESETTING,
        /** Building or resetting failed; not used again until the next start. */
        BROKEN
    }

    /** One cell of the grid. Mutated only on the main thread. */
    public static final class Slot {

        private final int index;
        private State state = State.EMPTY;
        private String templateId;
        private String templateHash;
        /** Template whose blocks are physically in the slot right now (may differ from the assignment). */
        private String contentId;
        private long lastUsed;
        /** When the slot last became ready (built or reset), epoch milliseconds. */
        private long readySince;
        private int uses;

        Slot(int index) {
            this.index = index;
        }

        public int index() {
            return index;
        }

        public State state() {
            return state;
        }

        public String templateId() {
            return templateId;
        }

        public String templateHash() {
            return templateHash;
        }

        /** Template whose blocks are currently in the slot, or {@code null} if it is clean. */
        public String contentId() {
            return contentId;
        }

        public long lastUsed() {
            return lastUsed;
        }

        public int uses() {
            return uses;
        }
    }

    /** Result of {@link #allocate}. */
    public sealed interface Allocation {

        /** A ready copy exists; the slot is now in use. */
        record Reuse(Slot slot) implements Allocation {
        }

        /**
         * The template has to be copied into the slot first (state is now {@link State#BUILDING}).
         *
         * @param previousContent template whose blocks must be cleared first, or {@code null}
         */
        record Build(Slot slot, String previousContent) implements Allocation {
        }

        /** Every slot is busy and the grid is full. */
        record Unavailable() implements Allocation {
        }
    }

    private final List<Slot> slots = new ArrayList<>();
    private final int maxSlots;

    public ArenaPool(int maxSlots) {
        if (maxSlots < 1) {
            throw new IllegalArgumentException("maxSlots must be positive");
        }
        this.maxSlots = maxSlots;
    }

    /**
     * Finds a slot for a match.
     *
     * @param forUse {@code true} for a match (may reuse a ready copy and replace other templates),
     *               {@code false} to pre-build a spare copy (only uses empty or new slots)
     */
    public Allocation allocate(String templateId, String templateHash, boolean forUse, long now) {
        if (forUse) {
            Optional<Slot> ready = slots.stream()
                    .filter(slot -> slot.state == State.READY && templateId.equals(slot.templateId)
                            && templateHash.equals(slot.templateHash))
                    .findFirst();
            if (ready.isPresent()) {
                Slot slot = ready.get();
                slot.state = State.IN_USE;
                slot.lastUsed = now;
                slot.uses++;
                return new Allocation.Reuse(slot);
            }
        }
        Optional<Slot> empty = slots.stream().filter(slot -> slot.state == State.EMPTY).findFirst();
        if (empty.isPresent()) {
            return startBuild(empty.get(), templateId, templateHash);
        }
        if (slots.size() < maxSlots) {
            Slot slot = new Slot(slots.size());
            slots.add(slot);
            return startBuild(slot, templateId, templateHash);
        }
        if (forUse) {
            Optional<Slot> victim = slots.stream()
                    .filter(slot -> slot.state == State.READY)
                    .min(Comparator.comparingLong(Slot::lastUsed));
            if (victim.isPresent()) {
                return startBuild(victim.get(), templateId, templateHash);
            }
        }
        return new Allocation.Unavailable();
    }

    private Allocation startBuild(Slot slot, String templateId, String templateHash) {
        String previous = slot.contentId;
        slot.state = State.BUILDING;
        slot.templateId = templateId;
        slot.templateHash = templateHash;
        return new Allocation.Build(slot, previous);
    }

    /** The template was copied in completely. */
    public void markBuilt(Slot slot) {
        markBuilt(slot, 0);
    }

    /** The template was copied in completely at {@code now}. */
    public void markBuilt(Slot slot, long now) {
        require(slot, State.BUILDING);
        slot.contentId = slot.templateId;
        slot.state = State.READY;
        slot.readySince = now;
    }

    /** A freshly built slot goes straight into a match. */
    public void markInUse(Slot slot, long now) {
        require(slot, State.READY);
        slot.state = State.IN_USE;
        slot.lastUsed = now;
        slot.uses++;
    }

    /** The match ended; the slot is being restored. */
    public void markResetting(Slot slot) {
        require(slot, State.IN_USE);
        slot.state = State.RESETTING;
    }

    /** The slot is an exact copy of its template again. */
    public void markReset(Slot slot) {
        markReset(slot, 0);
    }

    /** The slot is an exact copy of its template again, since {@code now}. */
    public void markReset(Slot slot, long now) {
        require(slot, State.RESETTING);
        slot.state = State.READY;
        slot.readySince = now;
    }

    /**
     * Ready copies nobody needs right now: of every template the {@code keep} most recently used ready copies stay;
     * the others are returned once they have been ready (unused) for at least {@code idleMillis}.
     */
    public List<Slot> idle(long now, long idleMillis, int keep) {
        List<Slot> idle = new ArrayList<>();
        java.util.Map<String, List<Slot>> byTemplate = new java.util.LinkedHashMap<>();
        for (Slot slot : slots) {
            if (slot.state == State.READY && slot.templateId != null) {
                byTemplate.computeIfAbsent(slot.templateId, id -> new ArrayList<>()).add(slot);
            }
        }
        for (List<Slot> ready : byTemplate.values()) {
            ready.sort(Comparator.comparingLong((Slot slot) -> Math.max(slot.lastUsed, slot.readySince)).reversed());
            for (Slot slot : ready.subList(Math.min(keep, ready.size()), ready.size())) {
                if (now - slot.readySince >= idleMillis) {
                    idle.add(slot);
                }
            }
        }
        return idle;
    }

    /**
     * An idle ready copy is given up (its chunks may unload): the slot becomes empty; its blocks count as leftovers,
     * cleared on the next build.
     */
    public void markReleased(Slot slot) {
        require(slot, State.READY);
        slot.state = State.EMPTY;
        slot.templateId = null;
        slot.templateHash = null;
    }

    /** Building or resetting failed. */
    public void markBroken(Slot slot) {
        slot.state = State.BROKEN;
    }

    /**
     * A template was deleted or re-saved: its ready copies become empty slots (their blocks are cleared on the
     * next build). Slots in use keep running and are released later.
     */
    public int invalidate(String templateId) {
        int count = 0;
        for (Slot slot : slots) {
            if (templateId.equals(slot.templateId) && slot.state == State.READY) {
                slot.state = State.EMPTY;
                slot.templateId = null;
                slot.templateHash = null;
                count++;
            }
        }
        return count;
    }

    /** Whether a slot in use belongs to an outdated template and must be emptied instead of reset. */
    public boolean isOutdated(Slot slot, String currentHash) {
        return currentHash == null || !currentHash.equals(slot.templateHash);
    }

    /** Marks a slot empty after its old content was cleared. */
    public void markCleared(Slot slot) {
        slot.state = State.EMPTY;
        slot.templateId = null;
        slot.templateHash = null;
        slot.contentId = null;
    }

    /** Marks a used slot of an outdated template as empty; its blocks are cleared on its next build. */
    public void markAbandoned(Slot slot) {
        slot.state = State.EMPTY;
        slot.templateId = null;
        slot.templateHash = null;
    }

    public Optional<Slot> slot(int index) {
        return index >= 0 && index < slots.size() ? Optional.of(slots.get(index)) : Optional.empty();
    }

    public List<Slot> slots() {
        return Collections.unmodifiableList(slots);
    }

    public int maxSlots() {
        return maxSlots;
    }

    public long count(String templateId, State state) {
        return slots.stream().filter(slot -> slot.state == state && templateId.equals(slot.templateId)).count();
    }

    private static void require(Slot slot, State expected) {
        if (slot.state != expected) {
            throw new IllegalStateException("Slot " + slot.index + " is " + slot.state + ", expected " + expected);
        }
    }
}
