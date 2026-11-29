package com.hospitality.room.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Sent by reservation-service when a guest checks out. */
public class StayConsumptionRequest {

    @NotBlank
    @Size(max = 40)
    private String reservationCode;

    @Size(max = 20)
    private String roomType;

    @Min(1)
    @Max(60)
    private int nights;

    @Min(1)
    @Max(20)
    private int guests;

    public String getReservationCode() { return reservationCode; }
    public void setReservationCode(String reservationCode) { this.reservationCode = reservationCode; }

    public String getRoomType() { return roomType; }
    public void setRoomType(String roomType) { this.roomType = roomType; }

    public int getNights() { return nights; }
    public void setNights(int nights) { this.nights = nights; }

    public int getGuests() { return guests; }
    public void setGuests(int guests) { this.guests = guests; }
}
