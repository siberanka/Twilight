/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.menu;

public enum MenuAction {
    STATUS("Status", "Version and last scan"),
    SCAN("Scan", "Read sources and report"),
    CONVERT("Convert", "Scan and build the Bedrock pack"),
    DEPLOY("Deploy", "Copy the build to Geyser"),
    ROLLBACK("Roll back", "Restore the previous snapshot"),
    RELOAD("Reload", "Read config.yml again"),
    DIAGNOSE("Diagnose", "Check the setup for problems"),
    NETWORK("Network", "Bedrock network statistics"),
    SOURCES("Sources", "Choose which plugins are read");

    public final String label;
    public final String description;

    MenuAction(String label, String description) {
        this.label = label;
        this.description = description;
    }

    public String label() {
        return label;
    }

    public String description() {
        return description;
    }

    public boolean longRunning() {
        return this == SCAN || this == CONVERT || this == DEPLOY || this == ROLLBACK;
    }
}
