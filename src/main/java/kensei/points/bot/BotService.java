package kensei.points.bot;

import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

@Service
@RequiredArgsConstructor
public class BotService {
    private final ParticipantRepository repository;
    private final EntityManager entityManager;

    List<ParticipantEntity> search(String prefix, int page) {
        return repository.findByFullNameStartingWithIgnoreCaseOrderByFullNameAscIdAsc(prefix, PageRequest.of(page, 50));
    }

    Optional<ParticipantEntity> participant(int id) {
        return repository.findById(id);
    }

    @Transactional
    public void finish(int aka, int red, int ao, int blue) {
        if (aka == ao) throw new IllegalArgumentException();
        // Lock participant rows in a consistent order across judges.
        if (aka < ao) {
            credit(aka, red);
            credit(ao, blue);
        } else {
            credit(ao, blue);
            credit(aka, red);
        }
    }

    private void credit(int id, int points) {
        if (repository.addPoints(id, points) != 1) throw new IllegalStateException("Спортсмена видалено зі списку");
    }

    @Transactional
    public int importRoster(String content) {
        var names = content.replaceFirst("^\uFEFF", "").lines().map(String::strip)
                .filter(s -> !s.isEmpty()).toList();
        if (names.isEmpty() || names.stream().anyMatch(s -> s.length() > 255 || s.chars().anyMatch(Character::isISOControl)))
            throw new IllegalArgumentException("Кожен рядок має містити ПІБ довжиною до 255 символів.");
        entityManager.createNativeQuery("lock table participants in share row exclusive mode").executeUpdate();
        var existing = repository.findAll();
        var known = new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
        existing.forEach(p -> known.add(p.getFullName()));
        int count = 0;
        for (var name : names) {
            if (!known.add(name)) continue;
            var participant = new ParticipantEntity();
            participant.setFullName(name);
            entityManager.persist(participant);
            count++;
        }
        return count;
    }

    List<String> results() {
        var all = repository.ranking();
        var chunks = new ArrayList<String>();
        var message = new StringBuilder("Рейтинг спортсменів\n");
        int place = 0, previous = -1;
        for (int i = 0; i < all.size(); i++) {
            var p = all.get(i);
            int points = Objects.requireNonNullElse(p.getPoints(), 0);
            if (i == 0 || points != previous) place = i + 1;
            previous = points;
            var line = place + ". " + p.getFullName() + " — " + points + "\n";
            if (message.length() + line.length() > 4096) {
                chunks.add(message.toString());
                message.setLength(0);
            }
            message.append(line);
        }
        if (all.isEmpty()) message.append("Список спортсменів порожній.");
        chunks.add(message.toString());
        return chunks;
    }
}
