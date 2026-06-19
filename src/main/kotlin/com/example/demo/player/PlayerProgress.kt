package com.example.demo.player

import jakarta.persistence.*
import java.time.Instant

@Entity
@Table(name = "player_progress")
data class PlayerProgress(
    @Id
    val playerId: String = "",

    @MapsId
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "player_id")
    val player: Player? = null,

    val finLiteracyScore: Int = 0,
    val level: Int = 1,
    val lastUpdated: Instant = Instant.now()
)
