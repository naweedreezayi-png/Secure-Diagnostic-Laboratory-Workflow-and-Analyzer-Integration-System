package com.kabul.labworkflow.grpc;

import io.grpc.Grpc;
import io.grpc.Metadata;
import io.grpc.ServerCall;
import io.grpc.ServerCallHandler;
import io.grpc.ServerInterceptor;
import io.grpc.Status;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Authenticates every gRPC call from an analyzer instrument.
 * <p>
 * Without this, anyone who can reach port 6565 could submit invented lab
 * results for any specimen - the most direct way to corrupt the system, and
 * a trivial attack. Each call must carry the shared secret in the
 * {@code x-analyzer-key} metadata header; calls without it (or with a wrong
 * one) are refused with {@code UNAUTHENTICATED} before any application code
 * runs. The comparison is constant-time so the key cannot be guessed from
 * response timing.
 */
public class AnalyzerAuthInterceptor implements ServerInterceptor {

    private static final Logger log = LoggerFactory.getLogger(AnalyzerAuthInterceptor.class);

    static final Metadata.Key<String> API_KEY_HEADER =
            Metadata.Key.of("x-analyzer-key", Metadata.ASCII_STRING_MARSHALLER);

    private final byte[] expectedKey;

    public AnalyzerAuthInterceptor(String expectedKey) {
        this.expectedKey = expectedKey.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public <ReqT, RespT> ServerCall.Listener<ReqT> interceptCall(ServerCall<ReqT, RespT> call,
                                                                  Metadata headers,
                                                                  ServerCallHandler<ReqT, RespT> next) {
        String provided = headers.get(API_KEY_HEADER);
        boolean valid = provided != null
                && MessageDigest.isEqual(provided.getBytes(StandardCharsets.UTF_8), expectedKey);
        if (!valid) {
            log.warn("SECURITY gRPC call rejected (missing/invalid analyzer key): method={} peer={}",
                    call.getMethodDescriptor().getFullMethodName(),
                    call.getAttributes().get(Grpc.TRANSPORT_ATTR_REMOTE_ADDR));
            call.close(Status.UNAUTHENTICATED.withDescription("Missing or invalid analyzer key"), new Metadata());
            return new ServerCall.Listener<ReqT>() {
            };
        }
        return next.startCall(call, headers);
    }
}
