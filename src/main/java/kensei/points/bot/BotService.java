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
        if (aka == ao || red < 0 || blue < 0) throw new IllegalArgumentException();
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
        if (repository.recordBout(id, points) != 1) throw new IllegalStateException("Спортсмена видалено зі списку");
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
        return RankingList.format(repository.ranking());
    }
}
