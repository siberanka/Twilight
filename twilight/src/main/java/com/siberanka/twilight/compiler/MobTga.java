/* Copyright (c) 2026 siberanka. Twilight License, see LICENSE. */
package com.siberanka.twilight.compiler;

import java.awt.image.BufferedImage;
import java.io.IOException;

/** BGRA TGA used by native Bedrock mob materials (alpha is also an eye/emissive mask). */
final class MobTga {
    private MobTga() {}
    static BufferedImage read(byte[] data) throws IOException {
        if (data.length < 18 || data[1] != 0 || (data[2] != 2 && data[2] != 10)
                || (data[16] != 32 && data[16] != 24)) throw new IOException("Unsupported TGA encoding");
        int w = u(data,12) + 256*u(data,13), h = u(data,14) + 256*u(data,15), stride = u(data,16)/8;
        if (w <= 0 || h <= 0 || (long)w*h > 1_048_576) throw new IOException("Invalid TGA size");
        var image = new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);
        int offset=18+u(data,0), pixel=0;
        boolean top=(data[17]&32)!=0, right=(data[17]&16)!=0;
        while (pixel<w*h) {
            if (offset >= data.length) throw new IOException("Truncated TGA");
            int header = data[2]==10 ? u(data,offset++) : 0;
            int count = (header&127)+1;
            boolean repeated = (header&128)!=0;
            if (count > w*h-pixel) throw new IOException("TGA run exceeds image");
            int colour=0;
            for (int i=0;i<count;i++) {
                if (i==0 || !repeated) {
                    if(offset+stride>data.length) throw new IOException("Truncated TGA pixel");
                    colour = ((stride==4?u(data,offset+3):255)<<24) | (u(data,offset+2)<<16)
                            | (u(data,offset+1)<<8) | u(data,offset);
                    offset+=stride;
                }
                int x=pixel%w,y=pixel/w;
                image.setRGB(right?w-1-x:x,top?y:h-1-y,colour);
                pixel++;
            }
        }
        return image;
    }

    static byte[] write(BufferedImage image) throws IOException {
        int w=image.getWidth(),h=image.getHeight();
        if (w<=0||h<=0||w>65_535||h>65_535||(long)w*h>1_048_576)
            throw new IOException("Entity texture exceeds TGA size limit");
        byte[] bytes=new byte[18+w*h*4+26];
        bytes[2]=2;bytes[12]=(byte)w;bytes[13]=(byte)(w>>>8);
        bytes[14]=(byte)h;bytes[15]=(byte)(h>>>8);bytes[16]=32;bytes[17]=8;
        int offset=18;
        for(int y=h-1;y>=0;y--)for(int x=0;x<w;x++){
            int p=image.getRGB(x,y);
            bytes[offset++]=(byte)p;bytes[offset++]=(byte)(p>>>8);
            bytes[offset++]=(byte)(p>>>16);bytes[offset++]=(byte)(p>>>24);
        }
        byte[] footer="TRUEVISION-XFILE.".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        System.arraycopy(footer,0,bytes,bytes.length-18,footer.length);
        return bytes;
    }

    /** Change the RGB of an eye overlay while keeping Bedrock's special material alpha values. */
    static BufferedImage eyes(BufferedImage body, BufferedImage overlay, int mask) throws IOException {
        if (body.getWidth()!=overlay.getWidth() || body.getHeight()!=overlay.getHeight())
            throw new IOException("Eye overlay UV dimensions differ from Bedrock's native body");
        var result=new BufferedImage(body.getWidth(),body.getHeight(),BufferedImage.TYPE_INT_ARGB);
        for(int y=0;y<body.getHeight();y++)for(int x=0;x<body.getWidth();x++){
            int p=body.getRGB(x,y),e=overlay.getRGB(x,y);
            result.setRGB(x,y,(e>>>24)==0?p:(mask<<24)|(e&0xFFFFFF));
        }
        return result;
    }

    static BufferedImage composite(BufferedImage base, BufferedImage overlay) throws IOException {
        if(base.getWidth()!=overlay.getWidth()||base.getHeight()!=overlay.getHeight())
            throw new IOException("Entity layer dimensions differ");
        BufferedImage result=new BufferedImage(base.getWidth(),base.getHeight(),BufferedImage.TYPE_INT_ARGB);
        var graphics=result.createGraphics();
        try {graphics.drawImage(base,0,0,null);graphics.drawImage(overlay,0,0,null);}
        finally {graphics.dispose();}
        return result;
    }
    private static int u(byte[] bytes,int i){return bytes[i]&255;}
}
