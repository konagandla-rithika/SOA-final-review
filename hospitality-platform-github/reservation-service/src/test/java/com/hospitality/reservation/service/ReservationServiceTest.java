package com.hospitality.reservation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.hospitality.reservation.client.PricingClient;
import com.hospitality.reservation.client.RoomClient;
import com.hospitality.reservation.dto.ReservationRequest;
import com.hospitality.reservation.entity.Reservation;
import com.hospitality.reservation.entity.ReservationStatus;
import com.hospitality.reservation.repository.ReservationRepository;
import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.mockito.ArgumentCaptor;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class ReservationServiceTest {

    private ReservationRepository repository;
    private RoomClient roomClient;
    private ReservationService service;

    @BeforeEach
    void setUp() {
        repository = mock(ReservationRepository.class);
        roomClient = mock(RoomClient.class);
        service = new ReservationService(repository, roomClient,
                mock(PricingClient.class), mock(RoomLockService.class));
    }

    @Test
    void rejectsCheckOutNotAfterCheckIn() {
        ReservationRequest request = new ReservationRequest();
        request.setRoomId(1L);
        request.setGuests(2);
        LocalDate day = LocalDate.now().plusDays(5);
        request.setCheckIn(day);
        request.setCheckOut(day);

        assertThatThrownBy(() -> service.create(request, "guest1"))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(e -> ((ResponseStatusException) e).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void rejectsCheckInInThePast() {
        ReservationRequest request = new ReservationRequest();
        request.setRoomId(1L);
        request.setGuests(2);
        request.setCheckIn(LocalDate.now().minusDays(1));
        request.setCheckOut(LocalDate.now().plusDays(2));

        assertThatThrownBy(() -> service.create(request, "guest1"))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void guestCannotReadSomeoneElsesReservation() {
        Reservation reservation = new Reservation();
        reservation.setGuestUsername("alice");
        reservation.setStatus(ReservationStatus.CONFIRMED);
        when(repository.findById(9L)).thenReturn(Optional.of(reservation));

        assertThatThrownBy(() -> service.findOne(9L, "mallory", "GUEST"))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(e -> ((ResponseStatusException) e).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(service.findOne(9L, "alice", "GUEST").getGuestUsername()).isEqualTo("alice");
    }

    private Reservation checkedInStay() {
        Reservation stay = new Reservation();
        stay.setReservationCode("RSV-TEST01");
        stay.setGuestUsername("alice");
        stay.setRoomId(5L);
        stay.setRoomType("DOUBLE");
        stay.setGuests(2);
        stay.setCheckIn(LocalDate.now().minusDays(3));
        stay.setCheckOut(LocalDate.now());
        stay.setStatus(ReservationStatus.CHECKED_IN);
        when(repository.findById(7L)).thenReturn(Optional.of(stay));
        when(repository.save(any(Reservation.class))).thenAnswer(inv -> inv.getArgument(0));
        return stay;
    }

    @Test
    @SuppressWarnings("unchecked")
    void checkOutAsksRoomServiceToDeductTheStaysStock() {
        checkedInStay();

        service.checkOut(7L);

        ArgumentCaptor<Map<String, Object>> body = ArgumentCaptor.forClass(Map.class);
        verify(roomClient).consumeStay(body.capture());
        assertThat(body.getValue())
                .containsEntry("reservationCode", "RSV-TEST01")
                .containsEntry("nights", 3)
                .containsEntry("guests", 2);
    }

    @Test
    void checkOutStillSucceedsWhenStockDeductionFails() {
        checkedInStay();
        when(roomClient.consumeStay(any())).thenThrow(new RuntimeException("room-service down"));

        assertThat(service.checkOut(7L).getStatus()).isEqualTo("CHECKED_OUT");
    }
}
