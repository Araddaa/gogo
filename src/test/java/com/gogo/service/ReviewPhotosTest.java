package com.gogo.service;
import com.gogo.config.ApiException;
import java.awt.image.BufferedImage;
import java.io.*;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class ReviewPhotosTest {
    byte[] png(int width,int height)throws IOException{var out=new ByteArrayOutputStream();ImageIO.write(new BufferedImage(width,height,BufferedImage.TYPE_INT_ARGB),"png",out);return out.toByteArray();}
    @Test void normalizesPngToJpegAndBoundsDimensions()throws Exception{
        var bytes=ReviewPhotos.normalize(png(2000,1000));assertEquals(0xff,bytes[0]&255);assertEquals(0xd8,bytes[1]&255);
        var image=ImageIO.read(new ByteArrayInputStream(bytes));assertEquals(1600,image.getWidth());assertEquals(800,image.getHeight());assertEquals(0xffffff,image.getRGB(0,0)&0xffffff);
    }
    @Test void rejectsOversizedInvalidAndHugeImages()throws Exception{
        assertThrows(ApiException.class,()->ReviewPhotos.normalize(new byte[2*1024*1024+1]));
        assertThrows(ApiException.class,()->ReviewPhotos.normalize("<svg></svg>".getBytes()));
        assertThrows(ApiException.class,()->ReviewPhotos.normalize(new byte[0]));
        byte[] huge=png(4000,3100);assertThrows(ApiException.class,()->ReviewPhotos.normalize(huge));
    }
}
