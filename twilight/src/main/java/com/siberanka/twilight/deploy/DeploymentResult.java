package com.siberanka.twilight.deploy;

import java.nio.file.Path;
import java.util.List;

public record DeploymentResult(boolean success, Path geyserDirectory, Path snapshot, List<String> deployedFiles,
                               String message, boolean restartRequired) {
    public DeploymentResult(boolean success, Path geyserDirectory, Path snapshot, List<String> deployedFiles, String message) {
        this(success, geyserDirectory, snapshot, deployedFiles, message, false);
    }

    /** The same deployment after Geyser registered it while running. */
    public DeploymentResult refreshed() {
        int restart = message.toLowerCase(java.util.Locale.ROOT).indexOf("restart the server");
        String done = (restart < 0 ? message : message.substring(0, restart)).replaceAll("[;.\\s]+$", "");
        return new DeploymentResult(success, geyserDirectory, snapshot, deployedFiles,
                done + ". Geyser registered the changes without a restart.", false);
    }
}
