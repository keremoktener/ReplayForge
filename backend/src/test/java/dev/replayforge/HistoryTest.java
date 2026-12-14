package dev.replayforge;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
class HistoryTest {
    @Autowired History history;
    @Test void durableRoundTripAndFirstDifference() {
        for (var scenario:Scenario.demos()) {
            history.save(scenario);
            var id=history.create(scenario);
            var original=scenario.build();
            while (!original.done()) history.append(id,original.step(),original.done());
            var saved=history.list().stream().filter(s->s.id().equals(id)).findFirst().orElseThrow();
            assertTrue(saved.complete());
            var operations=history.read(id,0);
            var replay=Replay.verify(saved.scenario().build(),operations,true);
            assertNull(replay.mismatch());
            assertEquals(original.state(),replay.actual().getLast().state());
            operations.remove(3);
            assertEquals(4L,Replay.verify(saved.scenario().build(),operations,true).mismatch());
        }
    }
}
