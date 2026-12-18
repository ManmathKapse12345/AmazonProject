package eksweater;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPEvent;
import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPResponse;
import eksweater.core.Line;
import eksweater.core.LineState;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class ApiHandlerTest {
    private static final JsonMapper JSON = new JsonMapper();

    /** Roll 1 needs 40 and has 38, roll 2 needs 38 and has 36, roll 3 needs 36 and has none. */
    static final String THREE = """
            {"budget": 1, "children": [
              {"roll": "1", "have": 38, "need": 40, "reusable": true},
              {"roll": "2", "have": 36, "need": 38, "reusable": true},
              {"roll": "3", "have": null, "need": 36, "reusable": false}]}""";

    private final MemoryStore store = new MemoryStore();
    private final ApiHandler api = new ApiHandler(store);

    @Test
    void createPlansSavesAndReturnsASecretToken() {
        JsonNode made = send(201, "POST /lines", null, THREE);

        assertEquals("[40]", made.at("/line/plan/buy").toString());
        assertEquals("[\"1\",\"2\",\"3\"]", made.at("/line/plan/chains/0/rolls").toString());
        assertEquals(made.get("line"), send(200, "GET /lines/{token}", token(made), null).get("line"));
        assertTrue(token(made).matches("[0-9a-f]{32}"), "128 random bits, got " + token(made));
        assertNotEquals(token(made), token(send(201, "POST /lines", null, THREE)));
    }

    @Test
    void aWholeLineDay() {
        String token = token(send(201, "POST /lines", null, THREE));

        JsonNode line = send(200, "POST /lines/{token}/start", token, "{\"bought\": {\"40\": 1}, \"version\": 0}").get("line");
        assertEquals("LINE_DAY", line.get("phase").asString());

        line = send(200, "POST /lines/{token}/receive", token, receive("1", 1)).get("line");
        assertEquals("{\"38\":1}", line.get("inHand").toString());

        line = send(200, "POST /lines/{token}/skip", token, "{\"roll\": \"2\", \"version\": 2}").get("line");
        assertEquals("SKIPPED", line.at("/status/2").asString());
        assertEquals(3, line.get("version").asInt());

        send(204, "DELETE /lines/{token}", token, null);
        send(404, "GET /lines/{token}", token, null);
        send(204, "DELETE /lines/{token}", token, null);
    }

    @Test
    void repeatedRollIsNamed() {
        String twice = THREE.replace("\"roll\": \"3\"", "\"roll\": \" 1 \"");

        assertEquals("Roll 1 is in the list twice", error(send(400, "POST /lines", null, twice)));
    }

    @Test
    void impossibleSizesNameTheRoll() {
        String shrinking = THREE.replace("\"have\": 36", "\"have\": 38");

        assertTrue(error(send(400, "POST /lines", null, shrinking)).contains("Roll 2"));
    }

    @Test
    void listAndBudgetHaveLimits() {
        send(201, "POST /lines", null, school(500, 50));
        send(400, "POST /lines", null, school(501, 50));
        send(400, "POST /lines", null, school(1, 51));
        send(400, "POST /lines", null, school(1, -1));
        send(400, "POST /lines", null, THREE.replace("\"roll\": \"3\"", "\"roll\": \"a full name here\""));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "null", "{", "[]", "{}", "{\"budget\": 1}", "{\"budget\": 1, \"children\": null}",
        "{\"budget\": 1, \"children\": [null]}", "{\"children\": []}",
        "{\"budget\": 1, \"children\": [{\"roll\": \"1\", \"have\": 38, \"reusable\": true}]}",
        "{\"budget\": 1, \"children\": [{\"roll\": \"1\", \"have\": 38.5, \"need\": 40, \"reusable\": true}]}",
        "{\"budget\": 1, \"children\": [{\"roll\": \"1\", \"have\": 38, \"need\": 40}]}"})
    void unreadableListsAreRefused(String body) {
        assertTrue(error(send(400, "POST /lines", null, body)).length() > 10);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"version\": 0}", "{\"bought\": {\"40\": null}, \"version\": 0}", "{\"bought\": {\"40\": 1}}",
        "{\"bought\": {\"forty\": 1}, \"version\": 0}", "{\"bought\": {\"39\": 1}, \"version\": 0}",
        "{\"bought\": {\"40\": -1}, \"version\": 0}", "{\"bought\": {\"40\": 51}, \"version\": 0}",
        "{\"bought\": {\"40\": 2147483647, \"38\": 2147483647}, \"version\": 0}"})
    void unreadableShoppingIsRefused(String body) {
        String token = token(send(201, "POST /lines", null, THREE));

        send(400, "POST /lines/{token}/start", token, body);
        assertEquals(0, store.load(token).orElseThrow().version());
    }

    @Test
    void unknownTokenIsNotFound() {
        send(404, "GET /lines/{token}", "nope", null);
        send(404, "POST /lines/{token}/start", "nope", "{\"bought\": {}, \"version\": 0}");
        send(404, "POST /lines/{token}/receive", "nope", receive("1", 0));
        send(404, "POST /lines/{token}/skip", "nope", "{\"roll\": \"1\", \"version\": 0}");
        send(404, "GET /elsewhere", null, null);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 3000})
    void tokenTheDatabaseRefusesIsNotFound(int length) {
        String token = "a".repeat(length);

        send(404, "GET /lines/{token}", token, null);
        send(404, "DELETE /lines/{token}", token, null);
        send(404, "POST /lines/{token}/receive", token, receive("1", 0));
    }

    @Test
    void unknownRollIsRefused() {
        String token = started(1);

        assertTrue(error(send(400, "POST /lines/{token}/receive", token, receive("99", 1))).contains("99"));
        send(400, "POST /lines/{token}/skip", token, "{\"version\": 1}");
    }

    @Test
    void staleVersionGetsTheCurrentLine() {
        String token = started(1);
        send(200, "POST /lines/{token}/receive", token, receive("1", 1));

        JsonNode late = send(409, "POST /lines/{token}/receive", token, receive("1", 1));

        assertEquals(2, late.at("/line/version").asInt());
        assertEquals("DONE", late.at("/line/status/1").asString());
    }

    @Test
    void losingARaceGetsTheWinnersLine() {
        String token = started(1);
        store.beforeNextSave = () -> store.save(token, Line.skip(store.load(token).orElseThrow(), "1"));

        JsonNode lost = send(409, "POST /lines/{token}/receive", token, receive("1", 1));

        assertEquals("SKIPPED", lost.at("/line/status/1").asString());
        assertEquals("{\"40\":1}", lost.at("/line/inHand").toString());
    }

    @Test
    void lineDeletedMidwayIsNotFound() {
        String token = started(1);
        store.beforeNextSave = () -> store.delete(token);

        send(404, "POST /lines/{token}/receive", token, receive("1", 1));
    }

    @Test
    void sweaterNotInHandIsAConflictThatChangesNothing() {
        String token = started(1);

        JsonNode refused = send(409, "POST /lines/{token}/receive", token, receive("3", 1));

        assertTrue(error(refused).contains("36"));
        assertEquals(1, refused.at("/line/version").asInt());
        assertEquals(1, store.load(token).orElseThrow().version());
    }

    @Test
    void tappingDoneAgainChangesNothing() {
        String token = started(2);
        send(200, "POST /lines/{token}/receive", token, receive("1", 1));

        JsonNode again = send(200, "POST /lines/{token}/receive", token, receive("1", 2));

        assertEquals(2, again.at("/line/version").asInt());
        assertEquals("{\"38\":1,\"40\":1}", sorted(again.at("/line/inHand")));
    }

    @Test
    void readsABodyTheGatewayEncoded() {
        APIGatewayV2HTTPEvent event = event("POST /lines", null,
                Base64.getEncoder().encodeToString(THREE.getBytes(StandardCharsets.UTF_8)));
        event.setIsBase64Encoded(true);

        assertEquals(201, api.handleRequest(event, null).getStatusCode());
    }

    // --- helpers ---

    private JsonNode send(int expectedStatus, String route, String token, String body) {
        APIGatewayV2HTTPResponse response = api.handleRequest(event(route, token, body), null);
        assertEquals(expectedStatus, response.getStatusCode(), route + " " + body + " -> " + response.getBody());
        return JSON.readTree(response.getBody() == null ? "{}" : response.getBody());
    }

    static APIGatewayV2HTTPEvent event(String route, String token, String body) {
        return APIGatewayV2HTTPEvent.builder().withRouteKey(route).withBody(body)
                .withPathParameters(token == null ? null : Map.of("token", token)).build();
    }

    private String started(int bought) {
        String token = token(send(201, "POST /lines", null, THREE));
        send(200, "POST /lines/{token}/start", token, "{\"bought\": {\"40\": " + bought + "}, \"version\": 0}");
        return token;
    }

    static String receive(String roll, long version) {
        return "{\"roll\": \"" + roll + "\", \"oldSweaterUsable\": true, \"version\": " + version + "}";
    }

    private static String school(int children, int budget) {
        return IntStream.range(0, children)
                .mapToObj(i -> "{\"roll\": \"R" + i + "\", \"have\": 30, \"need\": 34, \"reusable\": true}")
                .collect(Collectors.joining(",", "{\"budget\": " + budget + ", \"children\": [", "]}"));
    }

    private static String token(JsonNode reply) {
        return reply.get("token").asString();
    }

    private static String error(JsonNode reply) {
        return reply.get("error").asString();
    }

    private static String sorted(JsonNode object) {
        return object.properties().stream().sorted(Map.Entry.comparingByKey())
                .map(e -> "\"" + e.getKey() + "\":" + e.getValue()).collect(Collectors.joining(",", "{", "}"));
    }

    private static final class MemoryStore implements LineStore {
        private final Map<String, LineState> lines = new HashMap<>();
        private Runnable beforeNextSave = () -> { };

        @Override
        public Optional<LineState> load(String token) {
            refuseLikeDynamo(token);
            return Optional.ofNullable(lines.get(token));
        }

        @Override
        public boolean save(String token, LineState line) {
            Runnable first = beforeNextSave;
            beforeNextSave = () -> { };
            first.run();
            long saved = lines.containsKey(token) ? lines.get(token).version() : -1;
            if (saved != line.version() - 1) {
                return false;
            }
            lines.put(token, line);
            return true;
        }

        @Override
        public void delete(String token) {
            refuseLikeDynamo(token);
            lines.remove(token);
        }

        private static void refuseLikeDynamo(String token) {
            if (token.isEmpty() || token.getBytes(StandardCharsets.UTF_8).length > 2048) {
                throw new IllegalStateException("DynamoDB refuses this key");
            }
        }
    }
}
