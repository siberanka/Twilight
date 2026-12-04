package com.siberanka.twilight.source;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;

/** Updates only the expanded size in each central directory record of a fixture ZIP. */
public final class ZipSizeFixture {
    private ZipSizeFixture() {}

    public static void declareExpandedSize(Path archive, int size) throws IOException {
        byte[] bytes = Files.readAllBytes(archive);
        ByteBuffer zip = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        int end = bytes.length - 22;
        if (zip.getInt(end) != 0x06054b50) throw new IllegalArgumentException("Expected an uncommented fixture ZIP");
        int central = zip.getInt(end + 16);
        while (central < end) {
            if (zip.getInt(central) != 0x02014b50) throw new IllegalArgumentException("Invalid central directory");
            zip.putInt(central + 24, size);
            central += 46 + Short.toUnsignedInt(zip.getShort(central + 28))
                    + Short.toUnsignedInt(zip.getShort(central + 30)) + Short.toUnsignedInt(zip.getShort(central + 32));
        }
        Files.write(archive, bytes);
    }
}

