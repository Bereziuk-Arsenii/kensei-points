package kensei.points.bot;

import org.junit.jupiter.api.Test;
import static kensei.points.bot.Bout.Award.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

class BoutTest {
    @Test
    void scoresEachSideIndependentlyAndReversesOnlyAnAwardThatWasGiven() {
        var bout = new Bout();
        for (var award : new Bout.Award[]{IPPON, IPPON, WAZARI, YUKO, YUKO, YUKO, WAZARI}) {
            bout.adjust(0, award, 1);
        }
        assertEquals(29, bout.score(0));
        bout.adjust(1, IPPON, 1);
        bout.adjust(1, WAZARI, -1);
        assertEquals(9, bout.score(1));
        bout.adjust(0, WAZARI, -1);
        assertEquals(25, bout.score(0));
    }
}
