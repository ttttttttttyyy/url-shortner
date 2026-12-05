package com.url.shortly.shared.error.exceptions;


/** The account has reached its configured link quota. Maps to 403. */
public class PlanQuotaExceededException extends RuntimeException {

    private final int limit;

    public PlanQuotaExceededException(int limit) {
        super("Link limit of " + limit + " reached for the current plan.");
        this.limit = limit;
    }

    public int limit() {
        return limit;
    }
}
