package com.siberanka.twilight.integration.mob;
import org.junit.jupiter.api.Test;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
class TridentProjectileBridgeTest {
    @org.junit.jupiter.api.io.TempDir java.nio.file.Path root;
    @Test void missingPackAndMissingCatalogAreNormal() throws Exception {
        assertTrue(TridentProjectileBridge.readSelectors(root.resolve("not-generated.zip")).isEmpty());
        var pack=root.resolve("empty.zip");
        try(var out=new java.util.zip.ZipOutputStream(java.nio.file.Files.newOutputStream(pack))) {
            out.putNextEntry(new java.util.zip.ZipEntry("manifest.json"));
            out.write("{}".getBytes(java.nio.charset.StandardCharsets.UTF_8));out.closeEntry();
        }
        assertTrue(TridentProjectileBridge.readSelectors(pack).isEmpty());
    }
    @Test void readsGeneratedCatalogAndRejectsCorruptPack() throws Exception {
        var pack=root.resolve("generated.zip");
        try(var out=new java.util.zip.ZipOutputStream(java.nio.file.Files.newOutputStream(pack))) {
            out.putNextEntry(new java.util.zip.ZipEntry("twilight/trident-projectiles.json"));
            out.write("{\"format\":1,\"selectors\":{\"model=demo:trident\":2}}".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            out.closeEntry();
        }
        assertEquals(Map.of("model=demo:trident",2),TridentProjectileBridge.readSelectors(pack));
        java.nio.file.Files.writeString(pack,"not a zip");
        assertThrows(java.io.IOException.class,()->TridentProjectileBridge.readSelectors(pack));
    }
    @Test void authoritativeDirectionUsesMinecraftYawAndSignedElevation() {
        var fallback=new TridentProjectileBridge.Direction(37,12);
        for(double[] v:java.util.List.of(new double[]{0,-1,0},new double[]{0,1,0},
                new double[]{0,0,1},new double[]{0,0,-1},new double[]{1,0,0},new double[]{-1,0,0},
                new double[]{1,-2,3},new double[]{-3,2,-1})) {
            var d=TridentProjectileBridge.direction(v[0],v[1],v[2],fallback);
            double yaw=Math.toRadians(d.yaw()),pitch=Math.toRadians(d.elevation());
            double length=Math.hypot(Math.hypot(v[0],v[2]),v[1]);
            assertEquals(v[0]/length,-Math.sin(yaw)*Math.cos(pitch),1e-6);
            assertEquals(v[1]/length,Math.sin(pitch),1e-6);
            assertEquals(v[2]/length,Math.cos(yaw)*Math.cos(pitch),1e-6);
        }
        assertEquals(fallback,TridentProjectileBridge.direction(0,0,0,fallback));
        assertEquals(37f,TridentProjectileBridge.direction(0,-1,0,fallback).yaw());
    }
    @Test void selectsCarriedModelAndLeavesUnmatchedVanilla() {
        var selectors=Map.of("model=demo:sandstorm",1,"cmd=42",2);
        assertEquals(1,TridentProjectileBridge.select(selectors,"demo:sandstorm",null));
        assertEquals(2,TridentProjectileBridge.select(selectors,null,42));
        assertEquals(0,TridentProjectileBridge.select(selectors,"minecraft:trident",null));
    }
}
