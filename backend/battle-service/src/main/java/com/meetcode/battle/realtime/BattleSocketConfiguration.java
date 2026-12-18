package com.meetcode.battle.realtime;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.messaging.converter.MappingJackson2MessageConverter;
import org.springframework.messaging.converter.MessageConverter;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketTransportRegistration;
import org.springframework.web.socket.handler.WebSocketHandlerDecorator;
import org.springframework.web.socket.server.HandshakeInterceptor;
import org.springframework.web.socket.server.support.DefaultHandshakeHandler;

import java.net.URI;
import java.security.Principal;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

@Configuration
@EnableWebSocketMessageBroker
@BattleRealtimeEnabled
public class BattleSocketConfiguration implements WebSocketMessageBrokerConfigurer {
    public static final String PATH = "/ws/battles";
    private static final String PLAYER = BattleSocketTickets.Player.class.getName();
    static final String TICKET_PROTOCOL_PREFIX = "meetcode-ticket.";
    private final BattleSocketTickets tickets;
    private final BattleSocketRouting routing;
    private final BattleSocketSessions sessions;
    private final ObjectMapper mapper;
    private final String[] origins;

    BattleSocketConfiguration(BattleSocketTickets tickets, BattleSocketRouting routing, BattleSocketSessions sessions,
                              Environment environment, ObjectMapper mapper) {
        this.tickets = tickets;
        this.routing = routing;
        this.sessions = sessions;
        this.mapper = mapper;
        boolean local = environment.acceptsProfiles(Profiles.of("local", "test"));
        origins = Arrays.stream(environment.getRequiredProperty("BATTLE_WS_ALLOWED_ORIGINS").split(",", -1))
                .map(String::strip).toArray(String[]::new);
        for (String origin : origins) {
            URI uri = URI.create(origin);
            if (uri.getHost() == null || uri.getUserInfo() != null || !uri.getRawPath().isEmpty()
                    || uri.getRawQuery() != null || uri.getRawFragment() != null
                    || !("https".equals(uri.getScheme()) || local && "http".equals(uri.getScheme()))) {
                throw new IllegalStateException("Exact trusted battle socket origins are required");
            }
        }
    }

    @Override public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.setPreserveReceiveOrder(true);
        registry.addEndpoint(PATH).setAllowedOrigins(origins)
                .setHandshakeHandler(new DefaultHandshakeHandler() {
                    @Override protected Principal determineUser(ServerHttpRequest request, WebSocketHandler handler,
                                                                 Map<String, Object> attributes) {
                        return (Principal) attributes.remove(PLAYER);
                    }
                }).addInterceptors(new HandshakeInterceptor() {
                    @Override public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response,
                                                             WebSocketHandler handler, Map<String, Object> attributes) {
                        var servlet = ((ServletServerHttpRequest) request).getServletRequest();
                        String origin = servlet.getHeader("Origin");
                        if (origin != null && !Arrays.asList(origins).contains(origin)) {
                            response.setStatusCode(HttpStatus.FORBIDDEN);
                            return false;
                        }
                        var protocols = request.getHeaders().getValuesAsList("Sec-WebSocket-Protocol");
                        String ticket = protocols.size() == 2 && "v12.stomp".equals(protocols.getFirst())
                                && protocols.get(1).startsWith(TICKET_PROTOCOL_PREFIX)
                                ? protocols.get(1).substring(TICKET_PROTOCOL_PREFIX.length()) : null;
                        try {
                            var player = tickets.redeem(ticket);
                            if (player != null) {
                                attributes.put(PLAYER, player);
                                return true;
                            }
                            response.setStatusCode(HttpStatus.UNAUTHORIZED);
                        } catch (DataAccessException unavailable) {
                            response.setStatusCode(HttpStatus.SERVICE_UNAVAILABLE);
                        }
                        return false;
                    }

                    @Override public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response,
                                                         WebSocketHandler handler, Exception failure) { }
                });
    }

    @Override public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.enableSimpleBroker("/topic", "/queue").setHeartbeatValue(new long[]{10_000, 10_000})
                .setTaskScheduler(battleSocketHeartbeat());
        registry.setPreservePublishOrder(true);
        registry.setUserDestinationPrefix("/user");
    }

    @Override public boolean configureMessageConverters(List<MessageConverter> converters) {
        var json = new MappingJackson2MessageConverter();
        json.setObjectMapper(mapper);
        converters.add(json);
        return true;
    }

    @Bean ThreadPoolTaskScheduler battleSocketHeartbeat() {
        var scheduler = new ThreadPoolTaskScheduler();
        scheduler.setThreadNamePrefix("battle-socket-heartbeat-");
        return scheduler;
    }

    @Override public void configureClientInboundChannel(ChannelRegistration channel) {
        channel.taskExecutor().corePoolSize(2).maxPoolSize(4).queueCapacity(256);
        channel.interceptors(routing);
    }

    @Override public void configureClientOutboundChannel(ChannelRegistration channel) {
        channel.taskExecutor().corePoolSize(2).maxPoolSize(4).queueCapacity(256);
        channel.interceptors(new ChannelInterceptor() {
            @Override public Message<?> preSend(Message<?> message, MessageChannel outbound) {
                var headers = message.getHeaders();
                if (SimpMessageHeaderAccessor.getMessageType(headers) == SimpMessageType.MESSAGE
                        && !sessions.canDeliver(SimpMessageHeaderAccessor.getSessionId(headers))) return null;
                return message;
            }
        });
    }

    @Override public void configureWebSocketTransport(WebSocketTransportRegistration registration) {
        registration.setMessageSizeLimit(8 * 1024).setSendBufferSizeLimit(64 * 1024)
                .setSendTimeLimit(5000).setTimeToFirstMessage(5000)
                .addDecoratorFactory(handler -> new WebSocketHandlerDecorator(handler) {
                    @Override public void afterConnectionEstablished(WebSocketSession session) throws Exception {
                        if (!sessions.open(session)) {
                            session.close(CloseStatus.POLICY_VIOLATION);
                            return;
                        }
                        try { super.afterConnectionEstablished(session); }
                        catch (Exception failure) {
                            sessions.closed(session.getId());
                            throw failure;
                        }
                    }

                    @Override public void afterConnectionClosed(WebSocketSession session, CloseStatus close) throws Exception {
                        try { super.afterConnectionClosed(session, close); }
                        finally { sessions.closed(session.getId()); }
                    }
                });
    }
}
