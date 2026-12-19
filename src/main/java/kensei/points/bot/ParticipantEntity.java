package kensei.points.bot;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "participants")
public class ParticipantEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @Column(name = "full_name", nullable = false)
    private String fullName;

    @Column(name = "points")
    private Integer points = 0;

    @Column(name = "bout_count", nullable = false)
    private int boutCount;

    @Column(name = "best_bout_points", nullable = false)
    private int bestBoutPoints;

    @Column(name = "second_best_bout_points", nullable = false)
    private int secondBestBoutPoints;

    int rating() {
        return bestBoutPoints + secondBestBoutPoints;
    }
}
