package eksweater.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Decides which sweaters to buy and who passes theirs to whom.
 *
 * <p>Sizes are points and each child is a one-way road from the size they need to the size they give up, so one
 * sweater's journey is a path. Finding the best set of paths is a maximum-reward flow: send one sweater at a time
 * along the best path, where a path may undo part of an earlier choice, until no path helps anyone.
 */
public final class ChainPlanner {
    // Each reward outweighs any possible total of the ones below it, for up to 500 children.
    private static final long HAD_NONE = 1_000_000_000L;
    private static final long FITTED = 100_000L;
    private static final long ALREADY_PLANNED = 2L;
    private static final long BUY = -1L;

    private static final int START = 0;
    private static final int SHOP = 1;
    private static final int END = 2;
    private static final int FIRST_SIZE = 3;
    private static final int POINTS = FIRST_SIZE + (Child.LARGEST - Child.SMALLEST) / 2 + 1;

    private ChainPlanner() {
    }

    public static Plan plan(List<Child> waiting, Map<Integer, Integer> inHand, int budget, Set<String> alreadyPlanned) {
        List<Road> roads = new ArrayList<>();
        inHand.forEach((size, count) -> roads.add(new Road(START, point(size), count, 0, null)));
        roads.add(new Road(START, SHOP, budget, BUY, null));
        for (int p = FIRST_SIZE; p < POINTS; p++) {
            roads.add(new Road(SHOP, p, budget, 0, null));
            roads.add(new Road(p, END, Integer.MAX_VALUE, 0, null));
        }
        for (Child c : waiting) {
            long reward = FITTED
                    + (c.have() == null ? HAD_NONE : 0)
                    + (alreadyPlanned.contains(c.roll()) ? ALREADY_PLANNED : 0);
            roads.add(new Road(point(c.need()), c.releasesSweater() ? point(c.have()) : END, 1, reward, c));
        }
        while (sendOneSweater(roads)) {
            // keep going until no sweater can help anyone else
        }
        return toPlan(roads);
    }

    /** Bellman-Ford for the best path from START to END. Returns false when the best path helps nobody. */
    private static boolean sendOneSweater(List<Road> roads) {
        long[] best = new long[POINTS];
        Arrays.fill(best, Long.MIN_VALUE);
        best[START] = 0;
        Road[] via = new Road[POINTS];
        boolean[] undoing = new boolean[POINTS];
        for (boolean changed = true; changed;) {
            changed = false;
            for (Road r : roads) {
                if (r.used < r.capacity && best[r.from] != Long.MIN_VALUE && best[r.from] + r.reward > best[r.to]) {
                    best[r.to] = best[r.from] + r.reward;
                    via[r.to] = r;
                    undoing[r.to] = false;
                    changed = true;
                }
                if (r.used > 0 && best[r.to] != Long.MIN_VALUE && best[r.to] - r.reward > best[r.from]) {
                    best[r.from] = best[r.to] - r.reward;
                    via[r.from] = r;
                    undoing[r.from] = true;
                    changed = true;
                }
            }
        }
        if (best[END] <= 0) {
            return false;
        }
        for (int p = END; p != START;) {
            Road r = via[p];
            r.used += undoing[p] ? -1 : 1;
            p = undoing[p] ? r.to : r.from;
        }
        return true;
    }

    private static Plan toPlan(List<Road> roads) {
        List<Road> starts = roads.stream()
                .filter(r -> r.used > 0 && r.child == null && r.to >= FIRST_SIZE)
                .sorted(Comparator.<Road>comparingInt(r -> r.from).thenComparing(r -> -r.to))
                .toList();
        List<Road> children = new ArrayList<>(roads.stream().filter(r -> r.used > 0 && r.child != null).toList());
        int fitted = children.size();
        int hadNone = (int) children.stream().filter(r -> r.child.have() == null).count();

        List<Integer> buy = new ArrayList<>();
        List<Chain> chains = new ArrayList<>();
        for (Road start : starts) {
            for (int i = 0; i < start.used; i++) {
                List<String> rolls = new ArrayList<>();
                int at = start.to;
                for (Road next; (next = takeFrom(children, at)) != null; at = next.to) {
                    rolls.add(next.child.roll());
                }
                if (rolls.isEmpty()) {
                    continue; // another sweater of this size already went to the child this one was for
                }
                boolean bought = start.from == SHOP;
                int size = Child.SMALLEST + 2 * (start.to - FIRST_SIZE);
                chains.add(new Chain(size, bought, List.copyOf(rolls)));
                if (bought) {
                    buy.add(size);
                }
            }
        }
        return new Plan(List.copyOf(buy), List.copyOf(chains), fitted, hadNone);
    }

    private static Road takeFrom(List<Road> children, int point) {
        for (int i = 0; i < children.size(); i++) {
            if (children.get(i).from == point) {
                return children.remove(i);
            }
        }
        return null;
    }

    private static int point(int size) {
        return FIRST_SIZE + (Child.checkSize(size) - Child.SMALLEST) / 2;
    }

    private static final class Road {
        final int from;
        final int to;
        final int capacity;
        final long reward;
        final Child child;
        int used;

        Road(int from, int to, int capacity, long reward, Child child) {
            this.from = from;
            this.to = to;
            this.capacity = capacity;
            this.reward = reward;
            this.child = child;
        }
    }
}
