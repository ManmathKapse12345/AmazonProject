package eksweater.core;

import java.util.List;

/** {@code fitted} counts every child who receives a sweater; {@code hadNone} counts those who had none before. */
public record Plan(List<Integer> buy, List<Chain> chains, int fitted, int hadNone) {
}
