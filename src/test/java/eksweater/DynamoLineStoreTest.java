package eksweater;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import eksweater.core.Child;
import eksweater.core.Line;
import eksweater.core.LineState;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.BillingMode;
import software.amazon.awssdk.services.dynamodb.model.KeyType;
import software.amazon.awssdk.services.dynamodb.model.ScalarAttributeType;

/** Needs DynamoDB Local: {@code docker run -d --rm -p 127.0.0.1:8000:8000 amazon/dynamodb-local}. Skipped without it. */
class DynamoLineStoreTest {
    private static final String TABLE = "lines-" + UUID.randomUUID();
    private static DynamoDbClient db;

    private final String token = UUID.randomUUID().toString();
    private Instant now = Instant.parse("2026-12-19T04:00:00Z");
    private final LineStore store = new DynamoLineStore(db, TABLE, () -> now);

    @BeforeAll
    static void createTable() {
        assumeTrue(localDynamoIsRunning(), "DynamoDB Local is not running on port 8000");
        db = DynamoDbClient.builder().endpointOverride(URI.create("http://localhost:8000")).region(Region.AP_SOUTH_1)
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("dummy", "dummy"))).build();
        db.createTable(t -> t.tableName(TABLE).billingMode(BillingMode.PAY_PER_REQUEST)
                .keySchema(k -> k.attributeName("token").keyType(KeyType.HASH))
                .attributeDefinitions(a -> a.attributeName("token").attributeType(ScalarAttributeType.S)));
    }

    @Test
    void whatIsSavedComesBackTheSame() {
        LineState draft = draft();
        assertTrue(store.save(token, draft));
        assertEquals(Optional.of(draft), store.load(token));

        LineState started = Line.startDay(draft, Map.of(40, 2));
        assertTrue(store.save(token, started));
        LineState received = Line.receive(started, "1", false);
        assertTrue(store.save(token, received));

        assertEquals(Optional.of(received), store.load(token));
    }

    @Test
    void unknownTokenIsEmpty() {
        assertEquals(Optional.empty(), store.load(token));
    }

    @Test
    void aNewLineNeverReplacesAnother() {
        LineState first = draft();
        assertTrue(store.save(token, first));

        assertFalse(store.save(token, Line.draft(List.of(), 0)));
        assertEquals(Optional.of(first), store.load(token));
    }

    @Test
    void aDeletedLineCannotComeBack() {
        LineState draft = draft();
        assertTrue(store.save(token, draft));
        store.delete(token);

        assertEquals(Optional.empty(), store.load(token));
        assertFalse(store.save(token, Line.startDay(draft, Map.of(40, 1))));
        assertEquals(Optional.empty(), store.load(token));
    }

    @Test
    void aLineIsGoneThirtyDaysAfterItWasMadeEvenIfUsedSince() {
        LineState draft = draft();
        assertTrue(store.save(token, draft));
        now = now.plus(Duration.ofDays(29));
        assertTrue(store.save(token, Line.startDay(draft, Map.of(40, 1))));
        assertTrue(store.load(token).isPresent());

        now = now.plus(Duration.ofDays(1));

        assertEquals(Optional.empty(), store.load(token));
    }

    @Test
    void theBiggestLineFits() {
        List<Child> children = IntStream.range(0, 500)
                .mapToObj(i -> new Child("\u0939".repeat(9) + (100 + i), 30, 34, true)).toList();
        LineState big = Line.startDay(Line.draft(children, 50), Map.of(34, 50));

        assertTrue(store.save(token, Line.draft(children, 50)));
        assertTrue(store.save(token, big));
        assertEquals(Optional.of(big), store.load(token));
    }

    @Test
    void twentyTapsAtOnce() throws Exception {
        LineState draft = draft();
        assertTrue(store.save(token, draft));
        LineState next = Line.startDay(draft, Map.of(40, 1));

        List<Boolean> saved = twentyAtOnce(i -> store.save(token, next));

        assertEquals(1, saved.stream().filter(s -> s).count());
    }

    @Test
    void twentyPhonesOneSweater() throws Exception {
        List<Child> twenty = IntStream.range(0, 20).mapToObj(i -> new Child("R" + i, null, 40, false)).toList();
        LineState draft = Line.draft(twenty, 1);
        assertTrue(store.save(token, draft));
        assertTrue(store.save(token, Line.startDay(draft, Map.of(40, 1))));
        ApiHandler api = new ApiHandler(store);

        List<Integer> answers = twentyAtOnce(i -> api.handleRequest(ApiHandlerTest.event(
                "POST /lines/{token}/receive", token, ApiHandlerTest.receive("R" + i, 1)), null).getStatusCode());

        assertEquals(1, answers.stream().filter(s -> s == 200).count(), answers.toString());
        assertEquals(19, answers.stream().filter(s -> s == 409).count(), answers.toString());
        LineState after = store.load(token).orElseThrow();
        assertEquals(1, after.status().values().stream().filter(s -> s == LineState.Status.DONE).count());
        assertEquals(Map.of(), after.inHand());
    }

    // --- helpers ---

    private interface Tap<T> {
        T by(int phone) throws Exception;
    }

    private static <T> List<T> twentyAtOnce(Tap<T> tap) throws Exception {
        CyclicBarrier together = new CyclicBarrier(20);
        try (ExecutorService phones = Executors.newFixedThreadPool(20)) {
            List<Callable<T>> taps = new ArrayList<>();
            for (int i = 0; i < 20; i++) {
                int phone = i;
                taps.add(() -> {
                    together.await();
                    return tap.by(phone);
                });
            }
            List<T> results = new ArrayList<>();
            for (Future<T> f : phones.invokeAll(taps)) {
                results.add(f.get());
            }
            return results;
        }
    }

    private static LineState draft() {
        return Line.draft(List.of(new Child("1", 38, 40, true), new Child("2", 36, 38, false), new Child("3", null, 36, false)), 1);
    }

    private static boolean localDynamoIsRunning() {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress("localhost", 8000), 500);
            return true;
        } catch (IOException e) {
            return false;
        }
    }
}
