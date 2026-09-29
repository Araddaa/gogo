package com.gogo.config;

import com.gogo.model.User;
import jakarta.servlet.annotation.WebListener;
import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.HttpSessionEvent;
import jakarta.servlet.http.HttpSessionListener;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Invalidates other sessions after account credentials change on this server. */
@WebListener
public final class SessionRegistry implements HttpSessionListener {
    private static final Set<HttpSession> ACTIVE = ConcurrentHashMap.newKeySet();

    @Override public void sessionCreated(HttpSessionEvent event) { ACTIVE.add(event.getSession()); }
    @Override public void sessionDestroyed(HttpSessionEvent event) { ACTIVE.remove(event.getSession()); }

    public static void invalidateUserSessions(long userId,HttpSession except) {
        for(HttpSession session:ACTIVE) {
            if(session==except)continue;
            try {
                if(session.getAttribute("user") instanceof User user && user.userId()==userId)session.invalidate();
            }catch(IllegalStateException ignored) { /* Already expired. */ }
        }
    }
}
