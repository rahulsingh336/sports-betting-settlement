package com.sportygroup.betting.persistence.entity;

public class SettlementConflictException extends IllegalStateException {
    public SettlementConflictException(String message) {
        super(message);
    }
}
