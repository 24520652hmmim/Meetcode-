package com.meetcode.problem.security;

import com.meetcode.problem.storage.ArtifactStorage;
import com.meetcode.security.mvc.SecurityResponses;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

public class MachineAuthenticationFilter extends OncePerRequestFilter {
    private final Map<String,byte[]> hashes=new LinkedHashMap<>();
    private final SecurityResponses errors;
    private final boolean privateNetworkRequired;
    public MachineAuthenticationFilter(InternalSettings settings,SecurityResponses errors,boolean privateNetworkRequired) {
        this.errors=errors; this.privateNetworkRequired=privateNetworkRequired;
        add("submission",settings.submissionTokenHash()); add("evaluation",settings.evaluationTokenHash());
        add("recommendation",settings.recommendationTokenHash());
        if(new HashSet<>(hashes.values().stream().map(bytes -> new String(bytes,StandardCharsets.US_ASCII)).toList()).size()!=hashes.size())
            throw new IllegalStateException("Machine caller credentials must be distinct");
    }
    private void add(String caller,String hash) { if(hash!=null && !hash.isBlank()) hashes.put(caller,hash.getBytes(StandardCharsets.US_ASCII)); }
    @Override protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,FilterChain chain) throws ServletException,IOException {
        if(privateNetworkRequired) {
            try {
                var peer=java.net.InetAddress.getByName(request.getRemoteAddr());
                byte[] address=peer.getAddress();
                boolean privatePeer=peer.isLoopbackAddress() || peer.isSiteLocalAddress()
                        || address.length==16 && (address[0]&0xfe)==0xfc;
                if(!privatePeer) { errors.write(request,response,403,"ACCESS_DENIED","Private network required"); return; }
            } catch(java.net.UnknownHostException invalid) { errors.write(request,response,403,"ACCESS_DENIED","Private network required"); return; }
        }
        String authorization=request.getHeader("Authorization");
        String raw=authorization!=null && authorization.startsWith("Bearer ")?authorization.substring(7):null;
        if(raw==null || !raw.matches("[A-Za-z0-9_-]{43,128}")) {
            errors.write(request,response,401,"UNAUTHENTICATED","Machine authentication required"); return;
        }
        byte[] actual=ArtifactStorage.checksum(raw.getBytes(StandardCharsets.US_ASCII)).getBytes(StandardCharsets.US_ASCII);
        String match=null;
        for(var entry:hashes.entrySet()) if(MessageDigest.isEqual(actual,entry.getValue())) match=entry.getKey();
        if(match==null) { errors.write(request,response,401,"UNAUTHENTICATED","Invalid machine credential"); return; }
        var context=SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new UsernamePasswordAuthenticationToken(match,null,List.of(new SimpleGrantedAuthority("SERVICE_"+match))));
        SecurityContextHolder.setContext(context);
        try { chain.doFilter(request,response); } finally { SecurityContextHolder.clearContext(); }
    }
}
