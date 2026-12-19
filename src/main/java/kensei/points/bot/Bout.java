package kensei.points.bot;

import java.util.UUID;

final class Bout {
    enum Award {
        IPPON(9), WAZARI(4), YUKO(1);
        final int points;
        Award(int points) { this.points = points; }
    }

    final String token = UUID.randomUUID().toString();
    final ParticipantEntity[] athletes = new ParticipantEntity[2];
    private final int[][] counts = new int[2][Award.values().length];
    Integer selectionPrompt, menu, confirmation;
    boolean importing;

    void adjust(int side, Award award, int change) {
        int index = award.ordinal();
        counts[side][index] = Math.max(0, counts[side][index] + change);
    }

    int score(int side) {
        int total = 0;
        for (var award : Award.values()) total += counts[side][award.ordinal()] * award.points;
        return total;
    }
}
