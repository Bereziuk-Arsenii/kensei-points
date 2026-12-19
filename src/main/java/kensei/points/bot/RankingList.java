package kensei.points.bot;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

final class RankingList {
    private static final String TITLE = "Рейтинг спортсменів";
    private static final int MESSAGE_LIMIT = 4096;

    private RankingList() {}

    static List<String> format(List<ParticipantEntity> ranked) {
        if (ranked.isEmpty()) return List.of(TITLE + "\n\nСписок спортсменів порожній.");

        var chunks = new ArrayList<String>();
        var message = new StringBuilder(TITLE);
        int place = 0;
        int previousRating = -1;
        for (int i = 0; i < ranked.size(); i++) {
            var athlete = ranked.get(i);
            int rating = athlete.rating();
            if (rating != previousRating) place = i + 1;
            previousRating = rating;

            String entry = "\n\n%d. %s\nРейтинг %d · Бої %d · Усього %d".formatted(
                    place, athlete.getFullName(), rating, athlete.getBoutCount(),
                    Objects.requireNonNullElse(athlete.getPoints(), 0));
            if (message.length() + entry.length() > MESSAGE_LIMIT) {
                chunks.add(message.toString());
                message = new StringBuilder(TITLE);
            }
            message.append(entry);
        }
        chunks.add(message.toString());
        return chunks;
    }
}
