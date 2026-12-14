package dev.replayforge;

import static dev.replayforge.Model.*;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
class History {
  record Summary(
      UUID id,
      Instant created,
      Scenario scenario,
      boolean complete,
      long steps,
      long duration,
      long processed,
      long retries,
      long failures,
      long violations) {}

  private final JdbcTemplate db;
  private final ObjectMapper json;

  History(JdbcTemplate db, ObjectMapper json) {
    this.db = db;
    this.json = json;
  }

  private String encode(Object value) {
    try {
      return json.writeValueAsString(value);
    } catch (JsonProcessingException e) {
      throw new IllegalStateException(e);
    }
  }

  private <T> T decode(String value, Class<T> type) {
    try {
      return json.readValue(value, type);
    } catch (JsonProcessingException e) {
      throw new IllegalStateException(e);
    }
  }

  void save(Scenario scenario) {
    db.update(
        "insert into scenarios values (?,?::jsonb) on conflict(name) do update set"
            + " config=excluded.config",
        scenario.name(),
        encode(scenario));
  }

  List<Scenario> scenarios() {
    var all = new ArrayList<>(Scenario.demos());
    all.addAll(
        db.query(
            "select config from scenarios order by name",
            (r, i) -> decode(r.getString(1), Scenario.class)));
    return all;
  }

  UUID create(Scenario scenario) {
    UUID id = UUID.randomUUID();
    db.update("insert into runs(id,config) values (?,?::jsonb)", id, encode(scenario));
    return id;
  }

  Summary get(UUID id) {
    return summaries(" where id=?", id).stream().findFirst().orElseThrow();
  }

  List<Summary> list() {
    return summaries(" order by created desc");
  }

  private List<Summary> summaries(String clause, Object... args) {
    return db.query(
        "select * from runs" + clause,
        (r, i) ->
            new Summary(
                r.getObject("id", UUID.class),
                r.getTimestamp("created").toInstant(),
                decode(r.getString("config"), Scenario.class),
                r.getBoolean("complete"),
                r.getLong("steps"),
                r.getLong("duration"),
                r.getLong("processed"),
                r.getLong("retries"),
                r.getLong("failures"),
                r.getLong("violations")),
        args);
  }

  List<Operation> read(UUID id, long after) {
    return db.query(
        "select body from operations where run_id=? and seq>? order by seq",
        (r, i) -> decode(r.getString(1), Operation.class),
        id,
        after);
  }

  @Transactional
  public void append(UUID id, Operation operation, boolean done) {
    db.update(
        "insert into operations values (?,?,?::jsonb)",
        id,
        operation.sequence(),
        encode(operation));
    int updated =
        db.update(
            """
update runs set steps=?, duration=?, complete=?, processed=processed+?, retries=retries+?,
failures=failures+?, violations=violations+? where id=? and steps=? and not complete
""",
            operation.sequence(),
            operation.time(),
            done,
            operation.type().equals("PROCESS") ? 1 : 0,
            operation.type().equals("RETRY") ? 1 : 0,
            operation.failure().isEmpty() ? 0 : 1,
            operation.violations().size(),
            id,
            operation.sequence() - 1);
    if (updated != 1) throw new IllegalStateException("Stale run position");
  }
}
