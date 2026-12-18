import eksweater.core.Chain;
import eksweater.core.Child;
import eksweater.core.Line;
import eksweater.core.LineState;
import eksweater.core.Plan;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.ToIntBiFunction;
import java.util.stream.IntStream;

/**
 * How many children end up with a sweater that fits, when some are absent and some old sweaters turn out torn.
 * Uses the app's own planner and line day rules.
 *
 * <p>EVERY INPUT IS ASSUMED. This is a made-up school, not real data:
 * 300 children aged 6 to 16, needing sizes 24 to 40. 8% have no sweater. Of the rest, 40% fit, 30% are one size
 * too small, 20% two and 10% three, and 25% of the sweaters are too worn to pass on. The teacher knows all this when
 * making the list, and marks worn out the same as none, as the app does. Who is absent, and which other sweaters turn
 * out torn, is found out only on the day, each child by chance. 25% absent is close to the one real figure we have:
 * 75.9% of children were present in rural government primary schools on the day ASER 2024 visited.
 *
 * <p>Run: mvn -q compile && java -cp target/classes scripts/Simulation.java
 */
public class Simulation {
    private static final int SCHOOLS = 1000;
    private static final int CHILDREN = 300;
    private static final double NONE = .08;
    private static final double WORN_OUT = .25;

    /** Absent and torn are found out on the day. */
    private record Day(Set<String> absent, Set<String> torn) {
    }

    private record Result(List<Integer> bought, int fitted, int hadNone) {
    }

    public static void main(String[] args) {
        double[][] days = {{0, 0}, {.25, 0}, {0, .1}, {.25, .1}, {.25, .2}};
        System.out.println("Children fitted (of those, how many had none). Average of " + SCHOOLS + " made-up schools.");
        System.out.println("| Absent | Torn | Bought | Straight to a child with none | Biggest, passed down at random "
                + "| Biggest, passed down carefully | Our plan, never repaired | Ek Sweater |");
        System.out.println("|---|---|---|---|---|---|---|---|");
        double worstError = 0;
        for (double[] d : days) {
            for (int budget : new int[] {5, 10, 20}) {
                List<Result[]> runs = IntStream.range(0, SCHOOLS).parallel()
                        .mapToObj(seed -> run(seed, budget, d[0], d[1])).toList();
                StringBuilder row = new StringBuilder("| %.0f%% | %.0f%% | %d |".formatted(d[0] * 100, d[1] * 100, budget));
                for (int m = 0; m < 5; m++) {
                    int method = m;
                    double[] fitted = runs.stream().mapToDouble(r -> r[method].fitted()).toArray();
                    double[] hadNone = runs.stream().mapToDouble(r -> r[method].hadNone()).toArray();
                    row.append(" %.1f (%.1f) |".formatted(mean(fitted), mean(hadNone)));
                    worstError = Math.max(worstError, Math.max(error(fitted), error(hadNone)));
                }
                System.out.println(row);
            }
        }
        System.out.printf("Largest standard error of any average: %.2f%n", worstError);
    }

    private static Result[] run(int seed, int budget, double absentShare, double tornShare) {
        List<Child> school = school(new Random(seed));
        Random chance = new Random(seed + 1_000_000L);
        Day day = new Day(new HashSet<>(), new HashSet<>());
        for (Child c : school) { // two draws for every child, so every method meets the same day
            if (chance.nextDouble() < absentShare) {
                day.absent.add(c.roll());
            }
            if (chance.nextDouble() < tornShare) {
                day.torn.add(c.roll());
            }
        }
        Day perfect = new Day(Set.of(), Set.of());
        ToIntBiFunction<Child, List<Child>> anyone = (c, left) -> 0; // the school is in random order already
        ToIntBiFunction<Child, List<Child>> noneFirst = (c, left) -> c.have() == null ? 1 : 0;
        // Same as careful in web/list.js: the biggest old sweater someone waits for, else a child with none.
        ToIntBiFunction<Child, List<Child>> careful = (c, left) -> c.have() == null ? 1
                : left.stream().anyMatch(other -> other.need() == c.have()) ? c.have() : 0;

        List<Integer> forNone = school.stream().filter(c -> c.have() == null).limit(budget).map(Child::need).toList();
        List<Integer> random = byHand(school, budget, null, anyone, true, perfect).bought();
        List<Integer> biggest = byHand(school, budget, null, careful, true, perfect).bought();
        return new Result[] {
            byHand(school, budget, forNone, noneFirst, false, day),
            byHand(school, budget, random, anyone, true, day),
            byHand(school, budget, biggest, careful, true, day),
            neverRepaired(school, budget, day),
            app(school, budget, day),
        };
    }

    private static List<Child> school(Random r) {
        List<Child> misfits = new ArrayList<>();
        for (int roll = 1; roll <= CHILDREN; roll++) {
            int age = 6 + r.nextInt(11);
            long steps = Math.round((age - 5) * .75 + r.nextGaussian() * .6);
            int need = (int) Math.min(40, Math.max(24, 22 + 2 * steps));
            boolean none = r.nextDouble() < NONE;
            double small = r.nextDouble();
            int have = Math.max(22, need - 2 * (small < .4 ? 0 : small < .7 ? 1 : small < .9 ? 2 : 3));
            boolean wornOut = r.nextDouble() < WORN_OUT;
            if (!none && have == need) {
                continue; // it fits
            }
            boolean usable = !none && !wornOut;
            misfits.add(new Child("" + roll, usable ? have : null, need, usable));
        }
        return misfits;
    }

    /** No app: each sweater goes to the best child of that size who is here, then theirs to the next. */
    private static Result byHand(List<Child> school, int budget, List<Integer> bought,
            ToIntBiFunction<Child, List<Child>> rank,
            boolean passDown, Day day) {
        List<Child> left = new ArrayList<>(school);
        List<Integer> sizes = new ArrayList<>();
        int fitted = 0;
        int hadNone = 0;
        for (int i = 0; i < (bought == null ? budget : bought.size()) && !left.isEmpty(); i++) {
            int size = bought == null ? left.stream().mapToInt(Child::need).max().orElseThrow() : bought.get(i);
            sizes.add(size);
            while (size != 0) {
                int wanted = size;
                Child child = left.stream().filter(c -> c.need() == wanted)
                        .max(Comparator.comparingInt(c -> rank.applyAsInt(c, left))).orElse(null);
                if (child == null) {
                    break;
                }
                left.remove(child);
                if (day.absent.contains(child.roll())) {
                    continue; // call the next child of this size
                }
                fitted++;
                hadNone += child.have() == null ? 1 : 0;
                size = passDown && !day.torn.contains(child.roll()) ? gives(child) : 0;
            }
        }
        return new Result(sizes, fitted, hadNone);
    }

    /** Our plan on paper: a chain stops at the first child who is absent or whose old sweater is torn. */
    private static Result neverRepaired(List<Child> school, int budget, Day day) {
        Plan plan = Line.draft(school, budget).plan();
        Set<String> served = new HashSet<>();
        for (Chain chain : plan.chains()) {
            for (String roll : chain.rolls()) {
                if (day.absent.contains(roll)) {
                    break;
                }
                served.add(roll);
                if (day.torn.contains(roll)) {
                    break;
                }
            }
        }
        return count(school, served);
    }

    /** What a teacher with the app does: call the child on screen, tap what happened, follow the new plan. */
    private static Result app(List<Child> school, int budget, Day day) {
        LineState line = Line.draft(school, budget);
        Plan first = line.plan();
        Map<Integer, Integer> bought = new HashMap<>();
        first.buy().forEach(size -> bought.merge(size, 1, Integer::sum));
        Map<String, Child> byRoll = new HashMap<>();
        school.forEach(c -> byRoll.put(c.roll(), c));
        line = Line.startDay(line, bought);
        Set<String> served = new HashSet<>();
        String next = null;
        while (!line.plan().chains().isEmpty()) {
            // Same as nextStep in web/line.js: the child the last sweater was taken back for, else the first in the plan.
            List<String> planned = line.plan().chains().stream().flatMap(c -> c.rolls().stream()).toList();
            String roll = next != null && planned.contains(next) && line.inHand().containsKey(byRoll.get(next).need())
                    ? next : planned.get(0);
            next = after(line.plan(), roll);
            if (day.absent.contains(roll)) {
                line = Line.skip(line, roll);
            } else {
                line = Line.receive(line, roll, !day.torn.contains(roll));
                served.add(roll);
            }
        }
        Result result = count(school, served);
        if (day.absent.isEmpty() && day.torn.isEmpty()
                && (result.fitted != first.fitted() || result.hadNone != first.hadNone())) {
            throw new AssertionError("With nothing going wrong, the day must match the plan");
        }
        return result;
    }

    private static String after(Plan plan, String roll) {
        for (Chain chain : plan.chains()) {
            int i = chain.rolls().indexOf(roll);
            if (i >= 0) {
                return i + 1 < chain.rolls().size() ? chain.rolls().get(i + 1) : null;
            }
        }
        throw new AssertionError("Roll " + roll + " is not in the plan");
    }

    private static Result count(List<Child> school, Set<String> served) {
        long none = school.stream().filter(c -> c.have() == null && served.contains(c.roll())).count();
        return new Result(List.of(), served.size(), (int) none);
    }

    private static int gives(Child c) {
        return c.have() == null ? 0 : c.have();
    }

    private static double mean(double[] values) {
        return Arrays.stream(values).average().orElseThrow();
    }

    private static double error(double[] values) {
        double mean = mean(values);
        double squares = Arrays.stream(values).map(v -> (v - mean) * (v - mean)).sum();
        return Math.sqrt(squares / (values.length - 1) / values.length);
    }
}
