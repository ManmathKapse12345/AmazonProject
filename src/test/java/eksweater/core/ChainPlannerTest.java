package eksweater.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeout;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class ChainPlannerTest {

    @Test
    void oneBigSweaterReachesTheChildWithNone() {
        Plan p = buy(1, has("A", 38, 40), has("B", 36, 38), none("C", 36));

        assertEquals(List.of(40), p.buy());
        assertEquals(List.of(new Chain(40, true, List.of("A", "B", "C"))), p.chains());
        assertEquals(3, p.fitted());
        assertEquals(1, p.hadNone());
    }

    @Test
    void childWithNoneBeatsLongerChain() {
        Plan p = buy(1, has("A", 38, 40), has("B", 36, 38), has("C", 34, 36), none("D", 24));

        assertEquals(List.of(new Chain(24, true, List.of("D"))), p.chains());
        assertEquals(1, p.hadNone());
    }

    @Test
    void tornSweaterEndsChain() {
        Plan p = buy(1, new Child("A", 38, 40, false), has("B", 36, 38));

        assertEquals(1, p.fitted());
    }

    @Test
    void usesSweaterInHandBeforeBuying() {
        Plan p = ChainPlanner.plan(List.of(none("C", 36)), Map.of(36, 1), 1, Set.of());

        assertEquals(List.of(), p.buy());
        assertEquals(List.of(new Chain(36, false, List.of("C"))), p.chains());
    }

    @Test
    void nothingToDo() {
        Plan empty = new Plan(List.of(), List.of(), 0, 0);

        assertEquals(empty, buy(5));
        assertEquals(empty, buy(0, none("A", 30)));
        assertEquals(empty, ChainPlanner.plan(List.of(none("A", 30)), Map.of(44, 2), 0, Set.of()));
    }

    @Test
    void replanKeepsPlannedChild() {
        List<Child> twins = List.of(has("A", 34, 36), has("B", 34, 36));

        for (String planned : List.of("A", "B")) {
            Plan p = ChainPlanner.plan(twins, Map.of(36, 1), 0, Set.of(planned));
            assertEquals(List.of(planned), p.chains().get(0).rolls());
        }
    }

    @Test
    void rejectsImpossibleChildren() {
        assertThrows(IllegalArgumentException.class, () -> none("A", 35));
        assertThrows(IllegalArgumentException.class, () -> none("A", 46));
        assertThrows(IllegalArgumentException.class, () -> none("A", 18));
        assertThrows(IllegalArgumentException.class, () -> has("A", 33, 36));
        assertThrows(IllegalArgumentException.class, () -> has("A", 36, 36));
        assertThrows(IllegalArgumentException.class, () -> has("A", 38, 36));
        assertThrows(IllegalArgumentException.class, () -> none(" ", 36));
        assertThrows(IllegalArgumentException.class, () -> none(null, 36));
    }

    @Test
    void matchesBruteForce() {
        for (int seed = 0; seed < 500; seed++) {
            Random r = new Random(seed);
            List<Child> children = randomChildren(r, r.nextInt(8), 20, 30);
            Map<Integer, Integer> inHand = randomHand(r);
            int budget = r.nextInt(3);

            Plan p = ChainPlanner.plan(children, inHand, budget, Set.of());

            int[] best = {0, 0, 0};
            search(children, 0, new TreeMap<>(inHand), budget, best, new HashSet<>());
            assertEquals(best[0] + " had none, " + best[1] + " fitted, " + best[2] + " left to spend",
                    p.hadNone() + " had none, " + p.fitted() + " fitted, " + (budget - p.buy().size()) + " left to spend",
                    "seed " + seed + " " + children + " in hand " + inHand + " budget " + budget);
        }
    }

    @Test
    void everyChainIsPossible() {
        int longest = 0;
        for (int seed = 0; seed < 500; seed++) {
            Random r = new Random(seed);
            List<Child> children = randomChildren(r, r.nextInt(60), 20, 44);
            Map<Integer, Integer> inHand = randomHand(r);
            int budget = r.nextInt(6);

            Plan p = ChainPlanner.plan(children, inHand, budget, Set.of());

            assertPossible(p, children, inHand, budget, "seed " + seed);
            longest = Math.max(longest, p.chains().stream().mapToInt(c -> c.rolls().size()).max().orElse(0));
        }
        assertTrue(longest > 3, "random cases should include real chains, longest was " + longest);
    }

    @Test
    void fiveHundredChildrenUnderOneSecond() {
        List<Child> children = randomChildren(new Random(1), 500, 20, 44);

        Plan p = assertTimeout(Duration.ofSeconds(1), () -> ChainPlanner.plan(children, Map.of(), 50, Set.of()));

        assertEquals(50, p.buy().size());
    }

    // --- helpers ---

    private static Child has(String roll, int have, int need) {
        return new Child(roll, have, need, true);
    }

    private static Child none(String roll, int need) {
        return new Child(roll, null, need, false);
    }

    private static Plan buy(int budget, Child... children) {
        return ChainPlanner.plan(List.of(children), Map.of(), budget, Set.of());
    }

    private static List<Child> randomChildren(Random r, int n, int smallest, int largest) {
        List<Child> out = new ArrayList<>();
        int steps = (largest - smallest) / 2;
        for (int i = 0; i < n; i++) {
            int need = smallest + 2 * (1 + r.nextInt(steps));
            boolean hasNone = r.nextInt(5) == 0;
            int have = Math.max(smallest, need - 2 * (1 + r.nextInt(3)));
            out.add(hasNone ? none("R" + i, need) : new Child("R" + i, have, need, r.nextInt(4) != 0));
        }
        return out;
    }

    private static Map<Integer, Integer> randomHand(Random r) {
        Map<Integer, Integer> hand = new HashMap<>();
        for (int i = r.nextInt(3); i > 0; i--) {
            hand.merge(20 + 2 * r.nextInt(6), 1, Integer::sum);
        }
        return hand;
    }

    /** Tries every order of handing over, so it is right by construction and only usable on tiny cases. */
    private static void search(List<Child> children, int served, TreeMap<Integer, Integer> hand, int budget,
            int[] best, Set<String> seen) {
        if (!seen.add(served + "|" + hand + "|" + budget)) {
            return;
        }
        int hadNone = 0;
        for (int i = 0; i < children.size(); i++) {
            if ((served & 1 << i) != 0 && children.get(i).have() == null) {
                hadNone++;
            }
        }
        int fitted = Integer.bitCount(served);
        int[] now = {hadNone, fitted, budget};
        if (Arrays.compare(now, best) > 0) {
            System.arraycopy(now, 0, best, 0, 3);
        }
        for (int i = 0; i < children.size(); i++) {
            if ((served & 1 << i) != 0) {
                continue;
            }
            Child c = children.get(i);
            boolean available = hand.getOrDefault(c.need(), 0) > 0;
            if (!available && budget == 0) {
                continue;
            }
            TreeMap<Integer, Integer> next = new TreeMap<>(hand);
            if (available) {
                next.merge(c.need(), -1, Integer::sum);
                next.remove(c.need(), 0);
            }
            if (c.have() != null && c.reusable()) {
                next.merge(c.have(), 1, Integer::sum);
            }
            search(children, served | 1 << i, next, available ? budget : budget - 1, best, seen);
        }
    }

    private static void assertPossible(Plan p, List<Child> children, Map<Integer, Integer> inHand, int budget, String at) {
        Map<String, Child> byRoll = children.stream().collect(Collectors.toMap(Child::roll, Function.identity()));
        Map<Integer, Integer> handLeft = new HashMap<>(inHand);
        List<Integer> bought = new ArrayList<>();
        Set<String> served = new HashSet<>();
        int hadNone = 0;
        for (Chain chain : p.chains()) {
            assertFalse(chain.rolls().isEmpty(), at);
            if (chain.bought()) {
                bought.add(chain.startSize());
            } else {
                assertTrue(handLeft.merge(chain.startSize(), -1, Integer::sum) >= 0, at + ": used a sweater nobody has");
            }
            Integer offered = chain.startSize();
            for (String roll : chain.rolls()) {
                Child c = byRoll.get(roll);
                assertNotNull(c, at);
                assertTrue(served.add(roll), at + ": " + roll + " served twice");
                assertEquals(offered, c.need(), at + ": " + roll + " got the wrong size");
                offered = c.reusable() ? c.have() : null;
                hadNone += c.have() == null ? 1 : 0;
            }
        }
        assertEquals(p.buy().stream().sorted().toList(), bought.stream().sorted().toList(), at);
        assertTrue(bought.size() <= budget, at);
        assertEquals(served.size(), p.fitted(), at);
        assertEquals(hadNone, p.hadNone(), at);
    }
}
