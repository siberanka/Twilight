/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.menu;

import java.util.Arrays;
import java.util.List;

/** Button texts of the Bedrock operator forms (two lines: name, then detail). */
public final class FormText {
    private FormText() {}

    /** The main page button labels in action order. */
    public static List<String> mainButtons() {
        return Arrays.stream(MenuAction.values()).map(action -> action.label() + "\n" + action.description()).toList();
    }

    /** A source button: plugin name, then its mode and whether it is installed. */
    public static String sourceButton(String plugin, String mode, boolean installed) {
        return plugin + "\n" + mode + (installed ? "" : ", not installed");
    }
}
