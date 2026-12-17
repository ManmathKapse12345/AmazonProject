package eksweater.core;

import java.util.List;
import java.util.Map;

/**
 * Everything about one school's line. {@code inHand} is what the teacher is holding, by size.
 * {@code plan} covers only what is still to happen. {@code version} goes up by one with every change.
 */
public record LineState(List<Child> children, Map<String, Status> status, Map<Integer, Integer> inHand,
        Plan plan, Phase phase, long version) {

    public enum Status { WAITING, DONE, SKIPPED }

    public enum Phase { PLANNING, LINE_DAY }

    public LineState {
        children = List.copyOf(children);
        status = Map.copyOf(status);
        inHand = Map.copyOf(inHand);
    }
}
