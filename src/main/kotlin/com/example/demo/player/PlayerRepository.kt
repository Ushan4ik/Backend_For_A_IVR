package com.example.demo.player

import org.springframework.data.jpa.repository.JpaRepository

interface PlayerRepository : JpaRepository<Player, String> {
    fun findByEmail(email: String): Player?
}

interface PlayerProgressRepository : JpaRepository<PlayerProgress, String>
