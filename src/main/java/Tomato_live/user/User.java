package Tomato_live.user;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "users")
@Getter
@Setter
@NoArgsConstructor
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(
            nullable = false,
            unique = true,
            length = 254
    )
    private String email;

    @Column(nullable = false, length = 255)
    private String password;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Role role;

    @Enumerated(EnumType.STRING)
    @Column(
            name = "account_world",
            nullable = false,
            length = 16,
            updatable = false
    )
    private AccountWorld accountWorld = AccountWorld.VIRTUAL;

    @Column(nullable = false)
    private boolean enabled = true;

    @Column(
        name = "auth_version",
        nullable = false,
        insertable = false,
        updatable = false
    )
    private long authVersion;

    @Column(
            name = "created_at",
            nullable = false,
            updatable = false
    )
    private Instant createdAt;

    @PrePersist
    public void prePersist() {

        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }
}
