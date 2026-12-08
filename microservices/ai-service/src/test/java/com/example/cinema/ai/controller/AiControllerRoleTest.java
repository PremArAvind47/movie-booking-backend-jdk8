package com.example.cinema.ai.controller;

import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

// Fast tests (no Ollama): the role that goes to the tools comes from the login token, never from the caller.
class AiControllerRoleTest {

    private static UsernamePasswordAuthenticationToken login(String... authorities) {
        return new UsernamePasswordAuthenticationToken("someone", "n/a",
                List.of(authorities).stream().map(SimpleGrantedAuthority::new).toList());
    }

    @Test
    void adminTokenGivesAdmin() {
        assertEquals("ADMIN", AiController.roleOf(login("ROLE_ADMIN")));
    }

    @Test
    void userTokenGivesUser() {
        assertEquals("USER", AiController.roleOf(login("ROLE_USER")));
    }

    @Test
    void adminAmongOtherRolesStillGivesAdmin() {
        assertEquals("ADMIN", AiController.roleOf(login("ROLE_USER", "ROLE_ADMIN")));
    }

    @Test
    void noLoginGivesUserNeverAdmin() {
        assertEquals("USER", AiController.roleOf(null));
    }
}
