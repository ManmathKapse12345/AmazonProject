package eksweater.core;

/**
 * A child whose sweater does not fit. {@code have} is null when they have none.
 * {@code reusable} says whether their old sweater is good enough for someone else.
 */
public record Child(String roll, Integer have, int need, boolean reusable) {
    public static final int SMALLEST = 20;
    public static final int LARGEST = 44;
    private static final int LONGEST_ROLL = 12;

    public Child {
        if (roll == null || roll.isBlank()) {
            throw new IllegalArgumentException("Every child needs a roll number");
        }
        roll = roll.strip();
        if (roll.length() > LONGEST_ROLL) {
            throw new IllegalArgumentException("Use a roll number of at most " + LONGEST_ROLL + " characters, not a name");
        }
        checkSize(need);
        if (have != null && checkSize(have) >= need) {
            throw new IllegalArgumentException("Roll " + roll + ": size needed must be bigger than size " + have);
        }
    }

    static int checkSize(int size) {
        if (size < SMALLEST || size > LARGEST || size % 2 != 0) {
            throw new IllegalArgumentException(
                    "Size " + size + " is not an even number from " + SMALLEST + " to " + LARGEST);
        }
        return size;
    }

    boolean releasesSweater() {
        return have != null && reusable;
    }
}
