package com.serv.common;

/**
 * State of a support ticket (a conversation between a user and the admins).
 * <ul>
 *   <li>{@link #OPEN}: the last message comes from the user, an admin has to handle it.</li>
 *   <li>{@link #ANSWERED}: an admin replied; the user may write again, which reopens it.</li>
 *   <li>{@link #CLOSED}: an admin marked it as handled without replying; same reopening rule.</li>
 * </ul>
 */
public enum TicketStatus {
    OPEN, ANSWERED, CLOSED;

    /** Filter used by the admin inbox. */
    public enum Filter {
        /** Waiting for an admin ({@link #OPEN}). */
        PENDING,
        /** Already handled ({@link #ANSWERED} or {@link #CLOSED}). */
        HANDLED,
        ALL
    }
}
