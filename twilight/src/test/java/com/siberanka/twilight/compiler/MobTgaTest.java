package com.siberanka.twilight.compiler;
import java.awt.image.BufferedImage;
import java.io.IOException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MobTgaTest {
    @Test void preservesOrientationRgbAndMaterialAlpha() throws Exception {
        var original=new BufferedImage(2,2,BufferedImage.TYPE_INT_ARGB);
        original.setRGB(0,0,0xff123456);original.setRGB(1,0,0x03abcdef);
        original.setRGB(0,1,0x12010203);original.setRGB(1,1,0x00000000);
        var roundtrip=MobTga.read(MobTga.write(original));
        for(int y=0;y<2;y++)for(int x=0;x<2;x++)assertEquals(original.getRGB(x,y),roundtrip.getRGB(x,y));
        var overlay=new BufferedImage(2,2,BufferedImage.TYPE_INT_ARGB);
        overlay.setRGB(1,0,0xff44cc99);
        var eyes=MobTga.eyes(roundtrip,overlay,3);
        assertEquals(0x0344cc99,eyes.getRGB(1,0));
        assertEquals(0xff123456,eyes.getRGB(0,0));
    }
    @Test void readsRunLengthEncodedTga() throws Exception {
        byte[] data=new byte[23];data[2]=10;data[12]=2;data[14]=1;data[16]=32;data[17]=8;
        data[18]=(byte)129;data[19]=0x33;data[20]=0x22;data[21]=0x11;data[22]=18;
        var image=MobTga.read(data);
        assertEquals(0x12112233,image.getRGB(0,0));assertEquals(image.getRGB(0,0),image.getRGB(1,0));
    }

    @Test void rejectsEntityImagesOutsideTheirFormatBounds() throws Exception {
        var tooWide = new BufferedImage(65_536, 1, BufferedImage.TYPE_INT_ARGB);
        assertThrows(IOException.class, () -> MobTga.write(tooWide));

        var small = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        byte[] png = TextureSet.png(small);
        assertThrows(PngImages.TooLarge.class, () -> MobTextureCompiler.decode(png, 255));
        assertEquals(16, MobTextureCompiler.decode(png, 256).getWidth());
    }
}
