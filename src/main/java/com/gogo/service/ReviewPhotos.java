package com.gogo.service;
import com.gogo.config.ApiException;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import javax.imageio.ImageIO;
public final class ReviewPhotos {
    public static byte[] normalize(byte[] bytes) {
        if(bytes.length==0||bytes.length>2*1024*1024)throw new ApiException(400,"사진은 한 장당 2MB 이하로 선택해주세요.");
        try(var input=ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))){
            var readers=ImageIO.getImageReaders(input);if(!readers.hasNext())throw new IOException();var reader=readers.next();
            try{reader.setInput(input);String format=reader.getFormatName();if(!format.equalsIgnoreCase("JPEG")&&!format.equalsIgnoreCase("PNG"))throw new IOException();
                int w=reader.getWidth(0),h=reader.getHeight(0);if(w<1||h<1||(long)w*h>12_000_000)throw new ApiException(400,"사진 해상도는 1,200만 화소 이하로 선택해주세요.");
                BufferedImage source=reader.read(0);double scale=Math.min(1,1600.0/Math.max(w,h));BufferedImage output=new BufferedImage(Math.max(1,(int)(w*scale)),Math.max(1,(int)(h*scale)),BufferedImage.TYPE_INT_RGB);
                Graphics2D g=output.createGraphics();try{g.setColor(Color.WHITE);g.fillRect(0,0,output.getWidth(),output.getHeight());g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);g.drawImage(source,0,0,output.getWidth(),output.getHeight(),null);}finally{g.dispose();}
                var result=new ByteArrayOutputStream();if(!ImageIO.write(output,"jpeg",result))throw new IOException();return result.toByteArray();
            }finally{reader.dispose();}
        }catch(IOException|IllegalArgumentException e){throw new ApiException(400,"JPG 또는 PNG 사진 파일을 선택해주세요.");}
    }
    private ReviewPhotos(){}
}
