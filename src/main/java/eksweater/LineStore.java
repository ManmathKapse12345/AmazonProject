package eksweater;

import eksweater.core.LineState;
import java.util.Optional;

/** Where lines are kept, each under its secret token. */
interface LineStore {
    Optional<LineState> load(String token);

    /**
     * Saves one step: a new line (version 0) only if the token is unused, a change only if the saved line is exactly
     * one version behind. Returns false, saving nothing, when someone else got there first.
     */
    boolean save(String token, LineState line);

    void delete(String token);
}
