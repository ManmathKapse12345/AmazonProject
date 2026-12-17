package eksweater;

import static software.amazon.awssdk.services.dynamodb.model.AttributeValue.fromN;
import static software.amazon.awssdk.services.dynamodb.model.AttributeValue.fromS;

import eksweater.core.LineState;
import java.time.Duration;
import java.time.InstantSource;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.ConditionalCheckFailedException;
import tools.jackson.databind.json.JsonMapper;

/** One DynamoDB item per line. The version check and the write are a single step, so two phones cannot both win. */
final class DynamoLineStore implements LineStore {
    private static final Duration KEEP = Duration.ofDays(30);
    private static final JsonMapper JSON = new JsonMapper();

    private final DynamoDbClient db;
    private final String table;
    private final InstantSource clock;

    DynamoLineStore(DynamoDbClient db, String table, InstantSource clock) {
        this.db = db;
        this.table = table;
        this.clock = clock;
    }

    @Override
    public Optional<LineState> load(String token) {
        Map<String, AttributeValue> item =
                db.getItem(r -> r.tableName(table).key(key(token)).consistentRead(true)).item();
        // DynamoDB removes expired items late, sometimes by days, so check the date here too.
        if (item.isEmpty() || Long.parseLong(item.get("expires").n()) <= clock.instant().getEpochSecond()) {
            return Optional.empty();
        }
        return Optional.of(JSON.readValue(item.get("line").s(), LineState.class));
    }

    @Override
    public boolean save(String token, LineState line) {
        Map<String, AttributeValue> values = new HashMap<>();
        values.put(":line", fromS(JSON.writeValueAsString(line)));
        values.put(":version", number(line.version()));
        values.put(":expires", number(clock.instant().plus(KEEP).getEpochSecond()));
        String condition = "attribute_not_exists(#version)";
        if (line.version() > 0) {
            condition = "#version = :previous";
            values.put(":previous", number(line.version() - 1));
        }
        String onlyIf = condition;
        try {
            db.updateItem(r -> r.tableName(table).key(key(token))
                    .updateExpression("SET #line = :line, #version = :version, expires = if_not_exists(expires, :expires)")
                    .conditionExpression(onlyIf)
                    .expressionAttributeNames(Map.of("#line", "line", "#version", "version"))
                    .expressionAttributeValues(values));
            return true;
        } catch (ConditionalCheckFailedException e) {
            return false;
        }
    }

    @Override
    public void delete(String token) {
        db.deleteItem(r -> r.tableName(table).key(key(token)));
    }

    private static Map<String, AttributeValue> key(String token) {
        return Map.of("token", fromS(token));
    }

    private static AttributeValue number(long n) {
        return fromN(Long.toString(n));
    }
}
