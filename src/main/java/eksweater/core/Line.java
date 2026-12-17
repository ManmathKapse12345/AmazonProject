package eksweater.core;

import eksweater.core.LineState.Phase;
import eksweater.core.LineState.Status;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * What happens on line day. Every method returns a new state and leaves the old one alone.
 * After each change the rest of the line is planned again from the sweaters in hand, keeping children already planned.
 */
public final class Line {
    private static final int MOST_CHILDREN = 500;
    private static final int MOST_SWEATERS = 50;

    private Line() {
    }

    public static LineState draft(List<Child> children, int budget) {
        if (children.size() > MOST_CHILDREN) {
            throw new IllegalArgumentException("A line can have at most " + MOST_CHILDREN + " children");
        }
        if (budget < 0 || budget > MOST_SWEATERS) {
            throw new IllegalArgumentException("Sweaters to buy must be from 0 to " + MOST_SWEATERS);
        }
        Map<String, Status> status = new HashMap<>();
        for (Child c : children) {
            if (status.put(c.roll(), Status.WAITING) != null) {
                throw new IllegalArgumentException("Roll " + c.roll() + " is in the list twice");
            }
        }
        Plan plan = ChainPlanner.plan(children, Map.of(), budget, Set.of());
        return new LineState(children, status, Map.of(), plan, Phase.PLANNING, 0);
    }

    public static LineState startDay(LineState s, Map<Integer, Integer> actuallyBought) {
        if (s.phase() != Phase.PLANNING) {
            throw new IllegalStateException("Line day has already started");
        }
        Map<Integer, Integer> inHand = new HashMap<>();
        actuallyBought.forEach((size, count) -> {
            if (count < 0) {
                throw new IllegalArgumentException("Cannot have " + count + " sweaters of size " + size);
            }
            if (count > 0) {
                inHand.put(Child.checkSize(size), count);
            }
        });
        if (inHand.values().stream().mapToLong(Integer::longValue).sum() > MOST_SWEATERS) {
            throw new IllegalArgumentException("A line can start with at most " + MOST_SWEATERS + " sweaters");
        }
        return next(s, s.status(), inHand);
    }

    /** The child puts on the new sweater first. Only then does the old one, if usable, go back to the teacher. */
    public static LineState receive(LineState s, String roll, boolean oldSweaterUsable) {
        Child child = find(s, roll);
        if (s.status().get(roll) == Status.DONE) {
            return s;
        }
        if (!s.inHand().containsKey(child.need())) {
            throw new IllegalStateException("No size " + child.need() + " in hand for roll " + roll);
        }
        Map<Integer, Integer> inHand = new HashMap<>(s.inHand());
        inHand.computeIfPresent(child.need(), (size, count) -> count == 1 ? null : count - 1);
        if (child.have() != null && oldSweaterUsable) {
            inHand.merge(child.have(), 1, Integer::sum);
        }
        return next(s, with(s, roll, Status.DONE), inHand);
    }

    public static LineState skip(LineState s, String roll) {
        find(s, roll);
        if (s.status().get(roll) != Status.WAITING) {
            return s;
        }
        return next(s, with(s, roll, Status.SKIPPED), s.inHand());
    }

    private static Child find(LineState s, String roll) {
        if (s.phase() != Phase.LINE_DAY) {
            throw new IllegalStateException("Line day has not started");
        }
        return s.children().stream().filter(c -> c.roll().equals(roll)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Roll " + roll + " is not in this line"));
    }

    private static Map<String, Status> with(LineState s, String roll, Status status) {
        Map<String, Status> changed = new HashMap<>(s.status());
        changed.put(roll, status);
        return changed;
    }

    private static LineState next(LineState s, Map<String, Status> status, Map<Integer, Integer> inHand) {
        List<Child> waiting = s.children().stream().filter(c -> status.get(c.roll()) == Status.WAITING).toList();
        Set<String> planned = s.plan().chains().stream().flatMap(c -> c.rolls().stream()).collect(Collectors.toSet());
        Plan plan = ChainPlanner.plan(waiting, inHand, 0, planned);
        return new LineState(s.children(), status, inHand, plan, Phase.LINE_DAY, s.version() + 1);
    }
}
