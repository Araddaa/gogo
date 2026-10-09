package com.gogo.controller;
import com.gogo.config.ApiException;
import com.gogo.model.User;
import jakarta.servlet.http.*;
import java.io.*;
import java.lang.reflect.Proxy;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class ReviewServletTest {
    HttpServletRequest request(User user,String json){
        var input=com.gogo.config.JsonTest.input(json.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        var session=(HttpSession)Proxy.newProxyInstance(getClass().getClassLoader(),new Class[]{HttpSession.class},(p,m,a)->m.getName().equals("getAttribute")?user:null);
        return (HttpServletRequest)Proxy.newProxyInstance(getClass().getClassLoader(),new Class[]{HttpServletRequest.class},(p,m,a)->switch(m.getName()){case "getSession"->session;case "getContentType"->"application/json";case "getInputStream"->input;default->null;});
    }
    @Test void anonymousCannotWriteBeforeDatabaseAccess(){var e=assertThrows(ApiException.class,()->new ReviewServlet().doPost(request(null,"{}"),null));assertEquals(401,e.status);}
    @Test void rejectsUnknownActionBeforeDatabaseAccess(){var e=assertThrows(ApiException.class,()->new ReviewServlet().doPost(request(new User(1,"a","a"),"{\"placeId\":1,\"action\":\"HIDE\"}"),null));assertEquals(400,e.status);}
    @Test void rejectsMalformedRatingBeforeDatabaseAccess(){var e=assertThrows(ApiException.class,()->new ReviewServlet().doPost(request(new User(1,"a","a"),"{\"placeId\":1,\"rating\":6,\"title\":\"a\",\"content\":\"b\"}"),null));assertEquals(400,e.status);}
    Part part(String name,byte[] bytes){return (Part)Proxy.newProxyInstance(getClass().getClassLoader(),new Class[]{Part.class},(p,m,a)->switch(m.getName()){case "getName"->name;case "getSize"->(long)bytes.length;case "getInputStream"->new ByteArrayInputStream(bytes);default->null;});}
    HttpServletRequest upload(String body,Part... photos){
        var base=request(new User(1,"a","a"),"{}");var part=part("body",body.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        return (HttpServletRequest)Proxy.newProxyInstance(getClass().getClassLoader(),new Class[]{HttpServletRequest.class},(p,m,a)->switch(m.getName()){case "getContentType"->"multipart/form-data; boundary=test";case "getPart"->part;case "getParts"->java.util.List.of(photos);default->m.invoke(base,a);});
    }
    @Test void validatesPhotoCountAndActualImageBeforeDatabaseAccess(){
        var tooMany=assertThrows(ApiException.class,()->new ReviewServlet().doPost(upload("{\"keepPhotoIds\":[1,2,3]}",part("photos",new byte[]{1})),null));assertEquals(400,tooMany.status);
        var invalid=assertThrows(ApiException.class,()->new ReviewServlet().doPost(upload("{\"keepPhotoIds\":[]}",part("photos","<svg/>".getBytes())),null));assertEquals(400,invalid.status);
        var noIds=assertThrows(ApiException.class,()->new ReviewServlet().doPost(upload("{}"),null));assertEquals(400,noIds.status);
    }
}
