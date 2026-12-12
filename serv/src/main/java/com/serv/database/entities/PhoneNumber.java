package com.serv.database.entities;

import jakarta.persistence.Embeddable;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import lombok.Data;
import lombok.Getter;
import lombok.Setter;

/**
 * A phone number: country code and number.
 */
@Data
@Embeddable
public class PhoneNumber {
    private String countryCode;
    private String number;
}
