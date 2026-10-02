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
        var reader=new BufferedReader(new StringReader(json));
        var session=(HttpSession)Proxy.newProxyInstance(getClass().getClassLoader(),new Class[]{HttpSession.class},(p,m,a)->m.getName().equals("getAttribute")?user:null);
        return (HttpServletRequest)Proxy.newProxyInstance(getClass().getClassLoader(),new Class[]{HttpServletRequest.class},(p,m,a)->switch(m.getName()){case "getSession"->session;case "getContentType"->"application/json";case "getReader"->reader;default->null;});
    }
    @Test void anonymousCannotWriteBeforeDatabaseAccess(){var e=assertThrows(ApiException.class,()->new ReviewServlet().doPost(request(null,"{}"),null));assertEquals(401,e.status);}
    @Test void rejectsUnknownActionBeforeDatabaseAccess(){var e=assertThrows(ApiException.class,()->new ReviewServlet().doPost(request(new User(1,"a","a"),"{\"placeId\":1,\"action\":\"HIDE\"}"),null));assertEquals(400,e.status);}
    @Test void rejectsMalformedRatingBeforeDatabaseAccess(){var e=assertThrows(ApiException.class,()->new ReviewServlet().doPost(request(new User(1,"a","a"),"{\"placeId\":1,\"rating\":6,\"title\":\"a\",\"content\":\"b\"}"),null));assertEquals(400,e.status);}
}
