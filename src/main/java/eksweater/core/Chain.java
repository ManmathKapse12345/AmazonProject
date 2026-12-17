package eksweater.core;

import java.util.List;

/** One sweater's path: each child in {@code rolls} receives the size the child before them gave up. */
public record Chain(int startSize, boolean bought, List<String> rolls) {
}
