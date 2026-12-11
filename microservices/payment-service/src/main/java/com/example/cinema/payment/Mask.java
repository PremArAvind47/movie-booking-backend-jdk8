package com.example.cinema.payment;

/** Personal data in logs is hidden: "ravi" becomes "ra***". */
final class Mask {

    private Mask() {
    }

    static String of(String value) {
        if (value == null || value.isBlank()) {
            return "***";
        }
        return value.substring(0, Math.min(2, value.length())) + "***";
    }
}
