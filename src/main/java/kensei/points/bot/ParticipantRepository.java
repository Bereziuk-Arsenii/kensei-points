package kensei.points.bot;

import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface ParticipantRepository extends JpaRepository<ParticipantEntity, Integer> {
    List<ParticipantEntity> findByFullNameStartingWithIgnoreCaseOrderByFullNameAscIdAsc(String prefix, Pageable page);

    @Query("select p from ParticipantEntity p order by (p.bestBoutPoints + p.secondBestBoutPoints) desc, p.fullName, p.id")
    List<ParticipantEntity> ranking();

    @Modifying
    @Query(value = """
            UPDATE participants
            SET points = COALESCE(points, 0) + :score,
                bout_count = bout_count + 1,
                best_bout_points = GREATEST(best_bout_points, :score),
                second_best_bout_points = GREATEST(second_best_bout_points, LEAST(best_bout_points, :score))
            WHERE id = :id
            """, nativeQuery = true)
    int recordBout(int id, int score);
}
