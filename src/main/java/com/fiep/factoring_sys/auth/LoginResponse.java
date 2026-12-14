package com.fiep.factoring_sys.auth;

public class LoginResponse {

    private String token;
    private UserProfileResponse user;

    public LoginResponse(String token) {
        this(token, null);
    }

    public LoginResponse(String token, UserProfileResponse user) {
        this.token = token;
        this.user = user;
    }

    public String getToken() {
        return token;
    }

    public UserProfileResponse getUser() {
        return user;
    }
}
