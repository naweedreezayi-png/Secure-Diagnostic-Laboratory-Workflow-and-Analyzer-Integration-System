package com.kabul.labworkflow.websocket;

import com.kabul.labworkflow.security.JwtService;
import com.kabul.labworkflow.security.TokenRevocationService;
import io.jsonwebtoken.Claims;
import lombok.RequiredArgsConstructor;
import org.springframework.lang.NonNull;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Component;

import java.security.Principal;
import java.util.Optional;
import java.util.Set;

/**
 * Authenticates the STOMP CONNECT frame using the same JWT access token
 * used for REST/GraphQL, passed as an {@code Authorization: Bearer <token>}
 * STOMP header. Without a valid token the WebSocket handshake succeeds
 * (SockJS requires the HTTP handshake to succeed) but the STOMP session
 * itself is rejected, so no topic data reaches an unauthenticated client.
 * <p>
 * Also enforces topic-level authorization on SUBSCRIBE: {@code
 * /topic/notifications}, {@code /topic/results}, and {@code
 * /topic/work-queue} all carry internal operational detail (specimen
 * barcodes, workflow stages, QC status) and are restricted to the same
 * lab-staff roles as the equivalent REST endpoints
 * ({@link com.kabul.labworkflow.web.ResultsController},
 * {@link com.kabul.labworkflow.web.NotificationController}) - otherwise a
 * broadcast STOMP topic would silently bypass a restriction enforced
 * everywhere else, which is exactly the kind of inconsistency this
 * project's security review should not let through.
 */
@Component
@RequiredArgsConstructor
public class StompAuthChannelInterceptor implements ChannelInterceptor {

    private static final Set<String> LAB_STAFF_ROLES =
            Set.of("ROLE_LAB_TECHNICIAN", "ROLE_VERIFIER", "ROLE_ADMINISTRATOR", "ROLE_SECURITY_AUDITOR");

    /**
     * Topics restricted to lab-staff roles, matching the equivalent REST
     * endpoints ({@link com.kabul.labworkflow.web.ResultsController},
     * {@link com.kabul.labworkflow.web.NotificationController}): both
     * carry internal-state metadata (specimen barcodes, workflow stages,
     * QC status) that CLINICIAN/PATIENT accounts must not see, even as a
     * live broadcast.
     */
    private static final Set<String> RESTRICTED_TOPICS =
            Set.of("/topic/notifications", "/topic/results", "/topic/work-queue");

    private final JwtService jwtService;
    private final TokenRevocationService revocationService;

    @Override
    public Message<?> preSend(@NonNull Message<?> message, @NonNull MessageChannel channel) {
        StompHeaderAccessor accessor = StompHeaderAccessor.wrap(message);

        if (StompCommand.CONNECT.equals(accessor.getCommand())) {
            String authHeader = accessor.getFirstNativeHeader("Authorization");
            if (authHeader != null && authHeader.startsWith("Bearer ")) {
                String token = authHeader.substring("Bearer ".length());
                Optional<Claims> claims = jwtService.parse(token);
                if (claims.isPresent() && jwtService.isAccessToken(claims.get())
                        && !revocationService.isRevoked(claims.get())) {
                    var authorities = jwtService.authoritiesOf(claims.get());
                    var authentication = new UsernamePasswordAuthenticationToken(
                            claims.get().getSubject(), null, authorities);
                    accessor.setUser(authentication);
                    return message;
                }
            }
            throw new MessagingException("Missing or invalid WebSocket auth token");
        }

        if (StompCommand.SEND.equals(accessor.getCommand())) {
            // This application only ever pushes server -> client. With Spring's
            // simple broker a client could otherwise publish straight to a
            // /topic/... destination and every subscribed lab dashboard would
            // show its fake "QC failed" / "result released" events. Refuse all
            // client-originated SEND frames.
            throw new MessagingException("Clients may not publish messages");
        }

        if (StompCommand.SUBSCRIBE.equals(accessor.getCommand())) {
            String destination = accessor.getDestination();
            if (RESTRICTED_TOPICS.contains(destination) && !hasLabStaffAccess(accessor.getUser())) {
                throw new MessagingException("Not authorized to subscribe to " + destination);
            }
        }

        return message;
    }

    private boolean hasLabStaffAccess(Principal user) {
        if (!(user instanceof Authentication authentication)) {
            return false;
        }
        for (GrantedAuthority authority : authentication.getAuthorities()) {
            if (LAB_STAFF_ROLES.contains(authority.getAuthority())) {
                return true;
            }
        }
        return false;
    }
}
