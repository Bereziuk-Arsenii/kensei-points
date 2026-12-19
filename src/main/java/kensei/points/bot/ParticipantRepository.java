package kensei.points.bot;

import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface ParticipantRepository extends JpaRepository<ParticipantEntity, Integer> {
    List<ParticipantEntity> findByFullNameStartingWithIgnoreCaseOrderByFullNameAscIdAsc(String prefix, Pageable page);

    @Query("select p from ParticipantEntity p order by coalesce(p.points, 0) desc, p.fullName, p.id")
    List<ParticipantEntity> ranking();

    @Modifying
    @Query("update ParticipantEntity p set p.points = coalesce(p.points, 0) + :delta where p.id = :id")
    int addPoints(int id, int delta);
}
