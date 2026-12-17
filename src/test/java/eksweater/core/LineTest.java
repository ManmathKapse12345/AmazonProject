package eksweater.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import eksweater.core.LineState.Phase;
import eksweater.core.LineState.Status;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class LineTest {
    private static final Child A = has("A", 38, 40);
    private static final Child B = has("B", 36, 38);
    private static final Child C = none("C", 36);

    @Test
    void draftPlansButHandsOutNothing() {
        LineState s = Line.draft(List.of(A, B, C), 1);

        assertEquals(List.of(40), s.plan().buy());
        assertEquals(Map.of("A", Status.WAITING, "B", Status.WAITING, "C", Status.WAITING), s.status());
        assertEquals(Map.of(), s.inHand());
        assertEquals(Phase.PLANNING, s.phase());
        assertThrows(IllegalStateException.class, () -> Line.receive(s, "A", true));
        assertThrows(IllegalStateException.class, () -> Line.skip(s, "A"));
    }

    @Test
    void receivePutsOldSweaterInHand() {
        LineState before = lineDay(Map.of(40, 1), A, B, C);

        LineState after = Line.receive(before, "A", true);

        assertEquals(Map.of(38, 1), after.inHand());
        assertEquals(Status.DONE, after.status().get("A"));
        assertEquals(List.of(List.of("B", "C")), rolls(after));
        assertEquals(before.version() + 1, after.version());
    }

    @Test
    void receiveTwiceChangesNothing() {
        LineState once = Line.receive(lineDay(Map.of(40, 2), A, B, C), "A", true);

        assertEquals(Map.of(40, 1, 38, 1), once.inHand());
        assertEquals(once, Line.receive(once, "A", true));
    }

    @Test
    void cannotReceiveASizeNotInHand() {
        LineState s = lineDay(Map.of(40, 1), A, B, C);

        assertThrows(IllegalStateException.class, () -> Line.receive(s, "B", true));
        assertEquals(Map.of(40, 1), s.inHand());
        assertEquals(Status.WAITING, s.status().get("B"));
    }

    @Test
    void absentChildIsRoutedAround() {
        LineState s = lineDay(Map.of(40, 1), A, B, has("E", 36, 38), C);

        assertEquals(List.of(List.of("A", "E", "C")), rolls(Line.skip(s, "B")));
        assertEquals(List.of(List.of("A", "B", "C")), rolls(Line.skip(s, "E")));
        assertEquals(Status.SKIPPED, Line.skip(s, "B").status().get("B"));
    }

    @Test
    void absentChildWhoTurnsUpCanStillReceive() {
        LineState s = Line.skip(lineDay(Map.of(40, 1), A, B, C), "A");
        assertEquals(List.of(), rolls(s));

        s = Line.receive(s, "A", true);

        assertEquals(Status.DONE, s.status().get("A"));
        assertEquals(List.of(List.of("B", "C")), rolls(s));
    }

    @Test
    void skippingAChildWhoIsDoneChangesNothing() {
        LineState s = Line.receive(lineDay(Map.of(40, 1), A, B, C), "A", true);

        assertEquals(Status.DONE, s.status().get("A"));
        assertEquals(s, Line.skip(s, "A"));
    }

    @Test
    void tornOldSweaterStopsThatChainOnly() {
        LineState s = lineDay(Map.of(40, 1, 30, 1), A, B, has("P", 28, 30), none("Q", 28));

        s = Line.receive(s, "A", false);

        assertEquals(Map.of(30, 1), s.inHand());
        assertEquals(List.of(List.of("P", "Q")), rolls(s));
    }

    @Test
    void shopHadNo40() {
        LineState draft = Line.draft(List.of(A, B, C), 1);
        assertEquals(List.of(40), draft.plan().buy());

        LineState s = Line.startDay(draft, Map.of(38, 1, 40, 0));

        assertEquals(Map.of(38, 1), s.inHand());
        assertEquals(List.of(new Chain(38, false, List.of("B", "C"))), s.plan().chains());
        assertEquals(List.of(), s.plan().buy());
        assertEquals(Phase.LINE_DAY, s.phase());
    }

    @Test
    void startingTwiceIsRefused() {
        LineState s = Line.receive(lineDay(Map.of(40, 1), A, B, C), "A", true);

        assertThrows(IllegalStateException.class, () -> Line.startDay(s, Map.of(40, 1)));
    }

    @Test
    void rejectsImpossibleInput() {
        LineState draft = Line.draft(List.of(A), 1);
        assertThrows(IllegalArgumentException.class, () -> Line.startDay(draft, Map.of(40, -1)));
        assertThrows(IllegalArgumentException.class, () -> Line.startDay(draft, Map.of(39, 1)));

        LineState s = lineDay(Map.of(40, 1), A);
        assertThrows(IllegalArgumentException.class, () -> Line.receive(s, "nobody", true));
        assertThrows(IllegalArgumentException.class, () -> Line.skip(s, "nobody"));
    }

    @Test
    void followingThePlanReachesEveryoneInIt() {
        int reached = 0;
        for (int seed = 0; seed < 500; seed++) {
            Random r = new Random(seed);
            List<Child> children = randomChildren(r);
            LineState s = Line.draft(children, r.nextInt(6));
            int promised = s.plan().fitted();
            int promisedHadNone = s.plan().hadNone();
            Map<Integer, Integer> bought = new TreeMap<>();
            s.plan().buy().forEach(size -> bought.merge(size, 1, Integer::sum));

            s = Line.startDay(s, bought);
            for (int i = 0; i < promised; i++) {
                String next = s.plan().chains().get(r.nextInt(s.plan().chains().size())).rolls().get(0);
                s = Line.receive(s, next, find(children, next).reusable());
            }

            assertEquals(List.of(), s.plan().chains(), "seed " + seed);
            LineState end = s;
            List<Child> done = children.stream().filter(c -> end.status().get(c.roll()) == Status.DONE).toList();
            assertEquals(promised, done.size(), "seed " + seed);
            reached += promised;
            assertEquals(promisedHadNone, done.stream().filter(c -> c.have() == null).count(), "seed " + seed);
        }
        assertTrue(reached > 500, "random plans should reach many children, only " + reached);
    }

    @Test
    void promisedChildrenKeepTheirPlace() {
        for (int seed = 0; seed < 500; seed++) {
            Random r = new Random(seed);
            List<Child> children = randomChildren(r);
            LineState s = Line.startDay(Line.draft(children, 3), Map.of(44, 1, 38, 1, 32, 1));
            for (Child c : children) {
                Set<String> promised = promised(s);
                if (!promised.contains(c.roll())) {
                    s = Line.skip(s, c.roll());
                } else if (c.roll().equals(s.plan().chains().get(0).rolls().get(0))) {
                    s = Line.receive(s, c.roll(), c.reusable());
                    promised.remove(c.roll());
                }
                assertEquals(promised, promised(s), "seed " + seed + " after roll " + c.roll());
            }
        }
    }

    @Test
    void nobodyEndsUpWithLess() {
        int received = 0;
        for (int seed = 0; seed < 500; seed++) {
            Random r = new Random(seed);
            List<Child> children = randomChildren(r);
            Map<Integer, Integer> bought = new TreeMap<>();
            for (int i = r.nextInt(6); i > 0; i--) {
                bought.merge(20 + 2 * r.nextInt(13), 1, Integer::sum);
            }
            LineState s = Line.startDay(Line.draft(children, 3), bought);
            List<Integer> torn = new ArrayList<>();
            List<Integer> atStart = sweaters(s, torn);

            for (int step = 0; step < 80 && !children.isEmpty(); step++) {
                Child c = children.get(r.nextInt(children.size()));
                boolean usable = r.nextInt(4) != 0;
                boolean wasDone = s.status().get(c.roll()) == Status.DONE;
                if (r.nextInt(4) == 0) {
                    s = Line.skip(s, c.roll());
                } else if (wasDone || s.inHand().containsKey(c.need())) {
                    s = Line.receive(s, c.roll(), usable);
                    received += wasDone ? 0 : 1;
                    if (!wasDone && !usable && c.have() != null) {
                        torn.add(c.have());
                    }
                } else {
                    LineState now = s;
                    assertThrows(IllegalStateException.class, () -> Line.receive(now, c.roll(), usable));
                }
                assertEquals(atStart, sweaters(s, torn), "seed " + seed + " step " + step);
                assertTrue(s.inHand().values().stream().allMatch(n -> n > 0), "seed " + seed);
            }
        }
        assertTrue(received > 500, "random runs should hand over many sweaters, only " + received);
    }

    // --- helpers ---

    /** Every sweater in the school by size: worn (the new one once DONE, the old one until then), in hand, or torn. */
    private static List<Integer> sweaters(LineState s, List<Integer> torn) {
        List<Integer> all = new ArrayList<>(torn);
        for (Child c : s.children()) {
            if (s.status().get(c.roll()) == Status.DONE) {
                all.add(c.need());
            } else if (c.have() != null) {
                all.add(c.have());
            }
        }
        s.inHand().forEach((size, count) -> {
            for (int i = 0; i < count; i++) {
                all.add(size);
            }
        });
        return all.stream().sorted().toList();
    }

    private static LineState lineDay(Map<Integer, Integer> bought, Child... children) {
        return Line.startDay(Line.draft(List.of(children), 1), bought);
    }

    private static List<List<String>> rolls(LineState s) {
        return s.plan().chains().stream().map(Chain::rolls).toList();
    }

    private static Set<String> promised(LineState s) {
        return s.plan().chains().stream().flatMap(c -> c.rolls().stream()).collect(Collectors.toCollection(TreeSet::new));
    }

    private static Child find(List<Child> children, String roll) {
        return children.stream().filter(c -> c.roll().equals(roll)).findFirst().orElseThrow();
    }

    private static Child has(String roll, int have, int need) {
        return new Child(roll, have, need, true);
    }

    private static Child none(String roll, int need) {
        return new Child(roll, null, need, false);
    }

    private static List<Child> randomChildren(Random r) {
        List<Child> out = new ArrayList<>();
        for (int i = r.nextInt(40); i > 0; i--) {
            int need = 22 + 2 * r.nextInt(12);
            int have = Math.max(20, need - 2 * (1 + r.nextInt(3)));
            out.add(r.nextInt(5) == 0 ? none("R" + i, need) : new Child("R" + i, have, need, r.nextInt(4) != 0));
        }
        return out;
    }
}
