package com.example.cinema.auth;

/** The token the client must send in every later call: header  Authorization: Bearer <token> */
public record LoginResponse(String token, String tokenType, long expiresInSeconds) {
}
