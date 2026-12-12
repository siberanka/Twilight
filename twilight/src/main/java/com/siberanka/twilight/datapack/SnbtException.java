/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.datapack;

/** An SNBT error with its position in the input. */
public final class SnbtException extends RuntimeException {
    private final int position;

    /** Creates an error at the given character position. */
    public SnbtException(String message, int position) {
        super(message + " at " + position);
        this.position = position;
    }

    /** Returns the character position of the error. */
    public int position() {
        return position;
    }
}
