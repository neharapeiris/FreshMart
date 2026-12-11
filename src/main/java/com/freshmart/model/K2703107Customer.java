package com.freshmart.model;

import java.util.Locale;
import java.util.regex.Pattern;

/** Customer details, with ID zero reserved for a customer not yet stored in the database. */
public record K2703107Customer(
        long customerId,
        String nic,
        String fullName,
        String contactNumber,
        String deliveryAddress,
        String email) {

    private static final Pattern EMAIL_PATTERN =
            Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    private static final Pattern PHONE_CHARACTERS = Pattern.compile("^\\+?[0-9][0-9() -]*$");

    public K2703107Customer {
        if (customerId < 0) {
            throw new IllegalArgumentException("Customer ID cannot be negative.");
        }
        nic = requireText(nic, "NIC").toUpperCase(Locale.ROOT);
        fullName = requireText(fullName, "Full name");
        contactNumber = requireText(contactNumber, "Contact number");
        deliveryAddress = requireText(deliveryAddress, "Delivery address");
        email = requireText(email, "Email");

        if (!PHONE_CHARACTERS.matcher(contactNumber).matches()
                || countDigits(contactNumber) < 7 || countDigits(contactNumber) > 15) {
            throw new IllegalArgumentException(
                    "Contact number must contain 7 to 15 digits and valid phone characters.");
        }
        if (!EMAIL_PATTERN.matcher(email).matches()) {
            throw new IllegalArgumentException("Email address is invalid.");
        }
    }

    /** Convenience constructor for a customer that has not been registered yet. */
    public K2703107Customer(
            String nic,
            String fullName,
            String contactNumber,
            String deliveryAddress,
            String email) {
        this(0, nic, fullName, contactNumber, deliveryAddress, email);
    }

    public boolean isRegistered() {
        return customerId > 0;
    }

    private static String requireText(String value, String label) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(label + " is required.");
        }
        return value.trim();
    }

    private static long countDigits(String value) {
        return value.chars().filter(Character::isDigit).count();
    }
}
