package com.hospitality.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hospitality.auth.security.JwtTokenProvider;
import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest(properties = {
        "spring.profiles.active=test",
        "eureka.client.enabled=false",
        "spring.cloud.discovery.enabled=false",
        "security.internal.token=test-internal-token-0123456789",
        "security.jwt.secret=unit-test-secret-key-0123456789-abcdefghij"
})
@AutoConfigureMockMvc
class AuthApiIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired JwtTokenProvider tokens;

    private MockHttpServletRequestBuilder internal(MockHttpServletRequestBuilder b) {
        return b.header("X-Internal-Token", "test-internal-token-0123456789");
    }

    private static String user(String name, String role) {
        return "{\"username\":\"" + name + "\",\"email\":\"" + name + "@example.com\","
                + "\"password\":\"Passw0rd!x\",\"fullName\":\"Test User\""
                + (role == null ? "" : ",\"role\":\"" + role + "\"") + "}";
    }

    @Test
    void registerThenLoginIssuesATokenWithRoleClaim() throws Exception {
        mvc.perform(internal(post("/api/auth/register")).contentType(MediaType.APPLICATION_JSON)
                        .content(user("alice1", null)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("GUEST"));

        String login = mvc.perform(internal(post("/api/auth/login")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"alice1\",\"password\":\"Passw0rd!x\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andReturn().getResponse().getContentAsString();

        String token = login.replaceAll(".*\"accessToken\":\"([^\"]+)\".*", "$1");
        Claims claims = tokens.parse(token);
        assertThat(claims.getSubject()).isEqualTo("alice1");
        assertThat(claims.get("role", String.class)).isEqualTo("GUEST");
        assertThat(claims.getExpiration()).isAfter(claims.getIssuedAt());
    }

    @Test
    void selfRegistrationCannotAskForAdmin() throws Exception {
        mvc.perform(internal(post("/api/auth/register")).contentType(MediaType.APPLICATION_JSON)
                        .content(user("sneaky", "ADMIN")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("GUEST"));
    }

    @Test
    void wrongPasswordAndUnknownUserGiveTheSame401() throws Exception {
        mvc.perform(internal(post("/api/auth/register")).contentType(MediaType.APPLICATION_JSON)
                .content(user("bob1", null))).andExpect(status().isCreated());

        mvc.perform(internal(post("/api/auth/login")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"bob1\",\"password\":\"wrong-password\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid username or password"));
        mvc.perform(internal(post("/api/auth/login")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"nobody\",\"password\":\"wrong-password\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid username or password"));
    }

    @Test
    void duplicateUsernameIs409() throws Exception {
        mvc.perform(internal(post("/api/auth/register")).contentType(MediaType.APPLICATION_JSON)
                .content(user("carol1", null))).andExpect(status().isCreated());
        mvc.perform(internal(post("/api/auth/register")).contentType(MediaType.APPLICATION_JSON)
                        .content(user("carol1", null).replace("carol1@", "other@")))
                .andExpect(status().isConflict());
    }

    @Test
    void invalidRegistrationIs400() throws Exception {
        mvc.perform(internal(post("/api/auth/register")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"ab\",\"email\":\"not-an-email\",\"password\":\"short\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void onlyAdminRoleHeaderMayCreatePrivilegedUsers() throws Exception {
        mvc.perform(internal(post("/api/auth/users")).header("X-User-Role", "GUEST")
                        .contentType(MediaType.APPLICATION_JSON).content(user("staff1", "STAFF")))
                .andExpect(status().isForbidden());
        mvc.perform(internal(post("/api/auth/users")).header("X-User-Role", "ADMIN")
                        .contentType(MediaType.APPLICATION_JSON).content(user("staff2", "STAFF")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("STAFF"));
    }

    @Test
    void validateEndpointAcceptsGoodTokenAndRejectsGarbage() throws Exception {
        String token = tokens.generateToken(1L, "dave1", "GUEST");
        mvc.perform(internal(post("/api/auth/validate")).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.valid").value(true));
        mvc.perform(internal(post("/api/auth/validate")).header("Authorization", "Bearer not.a.jwt"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void callsWithoutInternalTokenAreForbidden() throws Exception {
        mvc.perform(get("/api/auth/me").header("X-User-Name", "alice1")).andExpect(status().isForbidden());
    }
}
