package kensei.points.bot;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class RankingTest {
    @Autowired
    private BotService service;
    @Autowired
    private ParticipantRepository repository;
    @Autowired
    private EntityManager entityManager;

    @Test
    @Transactional
    void ranksByTwoBestScoresAndKeepsCountAndTotal() {
        int a = repository.save(participant("Другий Спортсмен")).getId();
        int b = repository.save(participant("Андрій Спортсмен")).getId();
        int c = repository.save(participant("Третій Спортсмен")).getId();
        int d = repository.save(participant("Четвертий Спортсмен")).getId();

        service.finish(a, 10, b, 0);
        service.finish(a, 7, b, 13);
        service.finish(a, 15, b, 12);
        for (int i = 0; i < 4; i++) service.finish(c, 11, d, 0);
        entityManager.clear();

        var ranked = repository.ranking();
        assertEquals(List.of(b, a, c, d), ranked.stream().map(ParticipantEntity::getId).toList());
        assertStats(ranked.get(0), 25, 3, 25);
        assertStats(ranked.get(1), 25, 3, 32);
        assertStats(ranked.get(2), 22, 4, 44);
        assertStats(ranked.get(3), 0, 4, 0);
        assertEquals("""
                Рейтинг спортсменів

                1. Андрій Спортсмен
                Рейтинг 25 · Бої 3 · Усього 25

                1. Другий Спортсмен
                Рейтинг 25 · Бої 3 · Усього 32

                3. Третій Спортсмен
                Рейтинг 22 · Бої 4 · Усього 44

                4. Четвертий Спортсмен
                Рейтинг 0 · Бої 4 · Усього 0""", service.results().getFirst());
    }

    @Test
    void repeatsHeadingAndKeepsEveryAthleteTogetherAcrossMessages() {
        var participants = IntStream.range(0, 150)
                .mapToObj(i -> participant("Учасник " + i + " Довге Подвійне Прізвище"))
                .toList();
        var chunks = RankingList.format(participants);
        assertTrue(chunks.size() > 1);
        var names = new ArrayList<String>();
        for (var chunk : chunks) {
            assertTrue(chunk.startsWith("Рейтинг спортсменів\n\n"));
            assertTrue(chunk.length() <= 4096);
            for (var entry : chunk.substring("Рейтинг спортсменів\n\n".length()).split("\n\n")) {
                var lines = entry.lines().toList();
                assertEquals(2, lines.size());
                names.add(lines.getFirst().substring("1. ".length()));
                assertEquals("Рейтинг 0 · Бої 0 · Усього 0", lines.getLast());
            }
        }
        assertEquals(participants.stream().map(ParticipantEntity::getFullName).toList(), names);
    }

    @Test
    void rollsBackFirstCreditWhenSecondParticipantIsMissing() {
        int id = repository.save(participant("Тест Відкату")).getId();
        try {
            assertThrows(IllegalStateException.class, () -> service.finish(id, 9, Integer.MAX_VALUE, 4));
            assertStats(repository.findById(id).orElseThrow(), 0, 0, 0);
        } finally {
            repository.deleteById(id);
        }
    }

    @Test
    @Transactional
    void repeatedRosterImportPreservesPointsAndIgnoresCaseAndBom() {
        assertEquals(2, service.importRoster("\uFEFFПетренко Петро\r\nІваненко Іван\r\n"));
        var athletes = repository.ranking();
        int first = athletes.getFirst().getId();
        int second = athletes.getLast().getId();
        service.finish(first, 9, second, 4);
        assertEquals(1, service.importRoster("петренко петро\nІваненко Іван\nТретій Учасник"));
        entityManager.clear();
        assertEquals(3, repository.count());
        assertStats(repository.findById(first).orElseThrow(), 9, 1, 9);
        assertStats(repository.findById(second).orElseThrow(), 4, 1, 4);
    }

    private static ParticipantEntity participant(String name) {
        var participant = new ParticipantEntity();
        participant.setFullName(name);
        return participant;
    }

    private static void assertStats(ParticipantEntity participant, int rating, int bouts, int points) {
        assertEquals(rating, participant.rating());
        assertEquals(bouts, participant.getBoutCount());
        assertEquals(points, participant.getPoints());
    }
}
