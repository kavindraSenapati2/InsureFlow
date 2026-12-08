package com.insureflow.common.security;

/**
 * Supported RBAC roles across all InsureFlow microservices.
 */
public enum Role {
    CUSTOMER,
    ADJUSTER,
    ADMIN;

    public String authority() {
        return "ROLE_" + name();
    }
}
