package com.mka.enums;

public enum PulseCategory {
    GENERAL_NEWS("General News"),
    ENTERTAINMENT("Entertainment"),
    SPORTS("Sports"),
    TECHNOLOGY("Technology");

    private final String displayName;

    PulseCategory(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }

    public static PulseCategory fromString(String val) {
        if (val == null || val.isBlank()) {
            return GENERAL_NEWS;
        }
        String clean = val.trim().toUpperCase().replace(" ", "_");
        if (clean.equals("GENERAL") || clean.equals("NEWS") || clean.equals("WORLD") || clean.equals("POLITICS") || clean.equals("NATIONAL")) {
            return GENERAL_NEWS;
        }
        if (clean.equals("SPORT") || clean.equals("CRICKET")) {
            return SPORTS;
        }
        if (clean.equals("MOVIE") || clean.equals("MOVIES") || clean.equals("CINEMA")) {
            return ENTERTAINMENT;
        }
        if (clean.equals("TECH")) {
            return TECHNOLOGY;
        }
        try {
            return PulseCategory.valueOf(clean);
        } catch (IllegalArgumentException e) {
            return GENERAL_NEWS;
        }
    }
}
