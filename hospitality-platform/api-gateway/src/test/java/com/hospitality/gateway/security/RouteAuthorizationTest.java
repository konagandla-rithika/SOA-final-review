package com.hospitality.gateway.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class RouteAuthorizationTest {

    private final RouteAuthorization rules = new RouteAuthorization();

    @Test
    void guestCannotCreateRooms() {
        assertThat(rules.isAllowed("POST", "/api/rooms", "GUEST")).isFalse();
        assertThat(rules.isAllowed("POST", "/api/rooms", "ADMIN")).isTrue();
    }

    @Test
    void staffMayChangeRoomStatusButNotEditRooms() {
        assertThat(rules.isAllowed("PUT", "/api/rooms/3/status", "STAFF")).isTrue();
        assertThat(rules.isAllowed("PUT", "/api/rooms/3", "STAFF")).isFalse();
    }

    @Test
    void inventoryIsBackOfHouseOnly() {
        assertThat(rules.isAllowed("GET", "/api/inventory", "GUEST")).isFalse();
        assertThat(rules.isAllowed("POST", "/api/inventory/1/consume", "STAFF")).isTrue();
    }

    @Test
    void checkInNeedsStaffAndGuestsCanStillBook() {
        assertThat(rules.isAllowed("POST", "/api/reservations/5/check-in", "GUEST")).isFalse();
        assertThat(rules.isAllowed("POST", "/api/reservations", "GUEST")).isTrue();
    }

    @Test
    void missingRoleIsDenied() {
        assertThat(rules.isAllowed("GET", "/api/rooms", null)).isFalse();
    }
}
