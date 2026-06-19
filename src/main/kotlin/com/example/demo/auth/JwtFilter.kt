package com.example.demo.auth

import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.stereotype.Component
import org.springframework.web.filter.OncePerRequestFilter

@Component
class JwtFilter(private val jwtService: JwtService) : OncePerRequestFilter() {

    override fun doFilterInternal(req: HttpServletRequest, res: HttpServletResponse, chain: FilterChain) {
        val header = req.getHeader("Authorization")

        if (header != null && header.startsWith("Bearer ")) {
            try {
                val playerId = jwtService.extractPlayerId(header.substring(7))
                val auth = UsernamePasswordAuthenticationToken(playerId, null, emptyList())
                SecurityContextHolder.getContext().authentication = auth
            } catch (e: Exception) {
                // невалидный/истёкший токен — не аутентифицируем, запрос уйдёт на 401
            }
        }
        chain.doFilter(req, res)
    }
}
