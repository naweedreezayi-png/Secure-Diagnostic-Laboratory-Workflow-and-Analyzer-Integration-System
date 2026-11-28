package com.kabul.labworkflow.websocket;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketTransportRegistration;

/**
 * Live updates for the work queue and result status (SRS enhancement:
 * "usability" - the frontend no longer needs to poll). Clients connect to
 * {@code /ws} (SockJS fallback included for browsers/proxies that block
 * raw WebSocket) and subscribe to:
 * <ul>
 *   <li>{@code /topic/work-queue} - specimen custody/queue events</li>
 *   <li>{@code /topic/results} - result state changes (QC, verify, release, correct)</li>
 *   <li>{@code /topic/notifications} - SLA breaches and other alerts</li>
 * </ul>
 * Authentication for the STOMP CONNECT frame is handled by
 * {@link StompAuthChannelInterceptor}.
 */
@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    private final StompAuthChannelInterceptor stompAuthChannelInterceptor;
    private final String[] allowedOrigins;

    public WebSocketConfig(StompAuthChannelInterceptor stompAuthChannelInterceptor,
                            @Value("${app.cors.allowed-origins:http://localhost:8082}") String allowedOrigins) {
        this.stompAuthChannelInterceptor = stompAuthChannelInterceptor;
        this.allowedOrigins = allowedOrigins.split(",");
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.enableSimpleBroker("/topic");
        registry.setApplicationDestinationPrefixes("/app");
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint("/ws")
                // Only the configured front-end origins may open a socket (same list as
                // CORS). "*" would let any web page the user visits connect to this server.
                .setAllowedOriginPatterns(allowedOrigins)
                .withSockJS();
    }

    /**
     * Resource limits against WebSocket denial of service: oversized frames,
     * slow/stalled receivers that would pin memory, and connections that open
     * the socket but never authenticate (they are dropped after 10 seconds).
     */
    @Override
    public void configureWebSocketTransport(WebSocketTransportRegistration registration) {
        registration.setMessageSizeLimit(64 * 1024)
                .setSendBufferSizeLimit(512 * 1024)
                .setSendTimeLimit(20 * 1000)
                .setTimeToFirstMessage(10 * 1000);
    }

    @Override
    public void configureClientInboundChannel(org.springframework.messaging.simp.config.ChannelRegistration registration) {
        registration.interceptors(stompAuthChannelInterceptor);
    }
}
