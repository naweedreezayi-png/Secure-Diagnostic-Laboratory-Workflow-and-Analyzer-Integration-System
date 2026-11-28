package com.kabul.labworkflow.grpc;

import com.kabul.labworkflow.exception.IllegalWorkflowTransitionException;
import com.kabul.labworkflow.grpc.proto.*;
import com.kabul.labworkflow.service.ResultIngestionService;
import com.kabul.labworkflow.service.WorkQueueService;
import io.grpc.stub.StreamObserver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.devh.boot.grpc.server.service.GrpcService;

import java.util.Set;
import java.util.regex.Pattern;

/**
 * Implements the {@code AnalyzerService} gRPC contract defined in
 * {@code src/main/proto/analyzer.proto} (REQ-4.3.2). The stub base class and
 * message types imported above are generated at build time by the
 * protobuf-maven-plugin configured in {@code pom.xml}.
 * <p>
 * Every call has already been authenticated by {@link AnalyzerAuthInterceptor}.
 * On top of that, every field is validated here (length and character set)
 * before it touches business logic, so a malformed or hostile payload gets a
 * clean "rejected" answer instead of an exception, a database error, or text
 * smuggled into the logs.
 * <p>
 * Distributed tracing: the gRPC starter with the Micrometer/Brave dependencies
 * creates a span per inbound call, so a result can be correlated end-to-end
 * with the REST/GraphQL calls that surface it (REQ-4.3.4).
 */
@GrpcService
@RequiredArgsConstructor
@Slf4j
public class AnalyzerGrpcServiceImpl extends AnalyzerServiceGrpc.AnalyzerServiceImplBase {

    private static final Pattern ANALYZER_ID = Pattern.compile("^[A-Za-z0-9_.\\-]{1,64}$");
    private static final Pattern BARCODE = Pattern.compile("^[A-Za-z0-9\\-]{1,32}$");
    private static final Pattern TEST_CODE = Pattern.compile("^[A-Za-z0-9_\\-]{1,32}$");
    private static final Pattern NUMERIC_VALUE = Pattern.compile("^-?\\d{1,10}(\\.\\d{1,4})?$");
    private static final Pattern UNIT = Pattern.compile("^[A-Za-z0-9/%.^ \\-]{0,16}$");
    private static final Set<String> STATUSES = Set.of("ONLINE", "OFFLINE", "ERROR", "MAINTENANCE");

    private final ResultIngestionService resultIngestionService;
    private final WorkQueueService workQueueService;

    @Override
    public void submitResult(ResultSubmission request, StreamObserver<ResultAck> responseObserver) {
        String problem = validate(request);
        if (problem != null) {
            log.warn("SECURITY analyzer submission rejected: {}", problem);
            reply(responseObserver, false, null, "N/A", "Rejected: " + problem);
            return;
        }

        try {
            // Mark the work-queue item claimed by this analyzer, if one exists.
            workQueueService.claim(request.getSpecimenBarcode(), request.getAnalyzerId());

            ResultIngestionService.IngestOutcome outcome = resultIngestionService.ingest(
                    request.getAnalyzerId(),
                    request.getSpecimenBarcode(),
                    request.getTestCode(),
                    request.getResultValue(),
                    request.getUnit());
            reply(responseObserver, outcome.accepted(), outcome.resultId(), outcome.qcStatus(), outcome.message());
        } catch (IllegalWorkflowTransitionException e) {
            // e.g. the specimen has not been scanned into analysis yet.
            reply(responseObserver, false, null, "N/A", "Rejected: " + e.getMessage());
        } catch (RuntimeException e) {
            log.error("Unexpected error while ingesting an analyzer result", e);
            reply(responseObserver, false, null, "N/A", "Rejected: internal error");
        }
    }

    @Override
    public void reportStatus(AnalyzerStatus request, StreamObserver<StatusAck> responseObserver) {
        boolean valid = ANALYZER_ID.matcher(request.getAnalyzerId()).matches()
                && STATUSES.contains(request.getStatus());
        if (valid) {
            // Free text from outside is flattened to one printable line and
            // capped, so it cannot be used to forge additional log entries.
            String detail = request.getDetail().replaceAll("\\p{Cntrl}", " ");
            if (detail.length() > 200) {
                detail = detail.substring(0, 200);
            }
            log.info("Analyzer status: id={} status={} detail={}", request.getAnalyzerId(), request.getStatus(), detail);
        } else {
            log.warn("SECURITY analyzer status report rejected (invalid id or status)");
        }
        responseObserver.onNext(StatusAck.newBuilder().setReceived(valid).build());
        responseObserver.onCompleted();
    }

    /** Returns a short description of the first invalid field, or null if all are fine. */
    private String validate(ResultSubmission r) {
        if (!ANALYZER_ID.matcher(r.getAnalyzerId()).matches()) {
            return "invalid analyzer_id";
        }
        if (!BARCODE.matcher(r.getSpecimenBarcode()).matches()) {
            return "invalid specimen_barcode";
        }
        if (!TEST_CODE.matcher(r.getTestCode()).matches()) {
            return "invalid test_code";
        }
        if (!NUMERIC_VALUE.matcher(r.getResultValue()).matches()) {
            return "result_value must be a plain number";
        }
        if (!UNIT.matcher(r.getUnit()).matches()) {
            return "invalid unit";
        }
        return null;
    }

    private void reply(StreamObserver<ResultAck> observer, boolean accepted, String resultId, String qcStatus, String message) {
        ResultAck.Builder ack = ResultAck.newBuilder()
                .setAccepted(accepted)
                .setQcStatus(qcStatus == null ? "N/A" : qcStatus)
                .setMessage(message == null ? "" : message);
        if (resultId != null) {
            ack.setResultId(resultId);
        }
        observer.onNext(ack.build());
        observer.onCompleted();
    }
}
