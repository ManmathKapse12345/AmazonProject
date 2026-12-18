package eksweater;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.RequestHandler;
import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPEvent;
import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPResponse;
import com.fasterxml.jackson.annotation.JsonInclude;
import eksweater.core.Child;
import eksweater.core.Line;
import eksweater.core.LineState;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.InstantSource;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.UnaryOperator;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * The web API. There are no accounts: whoever has a line's token can see and change that line.
 * A change names the version it was made from, so a phone showing an old screen gets the current line (409) instead.
 */
public final class ApiHandler implements RequestHandler<APIGatewayV2HTTPEvent, APIGatewayV2HTTPResponse> {
    // A missing field is an error. Otherwise a missing "reusable" would quietly mean no.
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES)
            .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
            .build();

    private final LineStore store;

    /** Used by Lambda. */
    public ApiHandler() {
        this(new DynamoLineStore(DynamoDbClient.create(), System.getenv("TABLE"), InstantSource.system()));
    }

    ApiHandler(LineStore store) {
        this.store = store;
    }

    private record Create(List<Child> children, int budget) {
    }

    private record Start(Map<Integer, Integer> bought, long version) {
    }

    private record Receive(String roll, boolean oldSweaterUsable, long version) {
    }

    private record Skip(String roll, long version) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    private record Reply(String error, String token, LineState line) {
    }

    @Override
    public APIGatewayV2HTTPResponse handleRequest(APIGatewayV2HTTPEvent event, Context context) {
        String token = event.getPathParameters() == null ? null : event.getPathParameters().get("token");
        // DynamoDB throws on an empty or very long key. Other wrong tokens still go to it: wake() in web/api.js needs that.
        if (token != null && (token.isEmpty() || token.length() > 64)) {
            return notFound();
        }
        try {
            return switch (event.getRouteKey()) {
                case "POST /lines" -> create(read(event, Create.class));
                case "GET /lines/{token}" -> current(200, null, token);
                case "POST /lines/{token}/start" -> {
                    Start r = read(event, Start.class);
                    if (r.bought() == null || r.bought().containsValue(null)) {
                        throw new IllegalArgumentException("Say how many sweaters of each size were bought");
                    }
                    yield change(token, r.version(), line -> Line.startDay(line, r.bought()));
                }
                case "POST /lines/{token}/receive" -> {
                    Receive r = read(event, Receive.class);
                    yield change(token, r.version(), line -> Line.receive(line, r.roll(), r.oldSweaterUsable()));
                }
                case "POST /lines/{token}/skip" -> {
                    Skip r = read(event, Skip.class);
                    yield change(token, r.version(), line -> Line.skip(line, r.roll()));
                }
                case "DELETE /lines/{token}" -> {
                    store.delete(token);
                    yield APIGatewayV2HTTPResponse.builder().withStatusCode(204).build();
                }
                default -> reply(404, new Reply("There is nothing at this address", null, null));
            };
        } catch (IllegalArgumentException e) {
            return reply(400, new Reply(e.getMessage(), null, null));
        }
    }

    private APIGatewayV2HTTPResponse create(Create r) {
        if (r.children() == null || r.children().contains(null)) {
            throw new IllegalArgumentException("Send a list of children");
        }
        LineState line = Line.draft(r.children(), r.budget());
        // Made per request, not at start-up: SnapStart copies start-up state into every running copy.
        byte[] random = new byte[16];
        new SecureRandom().nextBytes(random);
        String token = HexFormat.of().formatHex(random);
        if (!store.save(token, line)) {
            throw new IllegalStateException("New token is already in use");
        }
        return reply(201, new Reply(null, token, line));
    }

    private APIGatewayV2HTTPResponse change(String token, long version, UnaryOperator<LineState> action) {
        Optional<LineState> found = store.load(token);
        if (found.isEmpty() || found.get().version() != version) {
            return current(409, "The line has changed. Here is the latest", token);
        }
        LineState before = found.get();
        LineState after;
        try {
            after = action.apply(before);
        } catch (IllegalStateException e) {
            return reply(409, new Reply(e.getMessage(), null, before));
        }
        if (after.version() == before.version() || store.save(token, after)) {
            return reply(200, new Reply(null, null, after));
        }
        return current(409, "The line has changed. Here is the latest", token);
    }

    private APIGatewayV2HTTPResponse current(int status, String error, String token) {
        return store.load(token)
                .map(line -> reply(status, new Reply(error, null, line)))
                .orElseGet(ApiHandler::notFound);
    }

    private static APIGatewayV2HTTPResponse notFound() {
        return reply(404, new Reply("This line was deleted or never existed", null, null));
    }

    private static <T> T read(APIGatewayV2HTTPEvent event, Class<T> type) {
        String body = event.getBody() == null ? "" : event.getBody();
        if (event.getIsBase64Encoded()) {
            body = new String(Base64.getDecoder().decode(body), StandardCharsets.UTF_8);
        }
        try {
            T request = JSON.readValue(body, type);
            if (request != null) {
                return request;
            }
        } catch (JacksonException e) {
            // Our own checks, such as a size that is too small, arrive wrapped by the JSON reader.
            if (e.getCause() instanceof IllegalArgumentException ours) {
                throw ours;
            }
        }
        throw new IllegalArgumentException("Something in this request is missing or not readable");
    }

    private static APIGatewayV2HTTPResponse reply(int status, Reply reply) {
        return APIGatewayV2HTTPResponse.builder().withStatusCode(status)
                .withHeaders(Map.of("Content-Type", "application/json", "Cache-Control", "no-store"))
                .withBody(JSON.writeValueAsString(reply)).build();
    }
}
