package com.kabul.labworkflow.graphql;

import com.kabul.labworkflow.domain.Result;
import com.kabul.labworkflow.domain.ResultVersion;
import com.kabul.labworkflow.repository.ResultRepository;
import com.kabul.labworkflow.repository.ResultVersionRepository;
import com.kabul.labworkflow.service.ResultAccessPolicy;
import lombok.RequiredArgsConstructor;
import org.springframework.graphql.data.method.annotation.Argument;
import org.springframework.graphql.data.method.annotation.QueryMapping;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;

import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Read-only GraphQL result view (REQ-4.8.2, REQ-4.8.3). Every query is
 * filtered through {@link ResultAccessPolicy}, which combines two checks:
 * visibility (is this result in a state anyone outside the lab may ever
 * see) and object-level ownership (does *this* caller own *this*
 * result). The second check matters specifically here: {@code
 * resultsByOrder}/{@code resultsBySpecimen} take a caller-supplied
 * identifier with no inherent scoping, so without it a CLINICIAN or
 * PATIENT could query any other party's order/specimen by guessing or
 * enumerating identifiers (IDOR). Query complexity/depth limiting
 * (REQ-4.8.3) is configured via {@link com.kabul.labworkflow.config.GraphQlConfig}.
 */
@Controller
@RequiredArgsConstructor
public class ResultGraphQLController {

    private final ResultRepository resultRepository;
    private final ResultVersionRepository resultVersionRepository;

    @PreAuthorize("isAuthenticated()")
    @QueryMapping
    public ResultView result(@Argument String id) {
        return resultRepository.findById(Long.valueOf(id))
                .filter(ResultAccessPolicy::isAccessible)
                .map(this::toView)
                .orElse(null);
    }

    @PreAuthorize("isAuthenticated()")
    @QueryMapping
    public List<ResultView> resultsByOrder(@Argument String orderNumber) {
        return resultRepository.findBySpecimen_Order_OrderNumber(orderNumber).stream()
                .filter(ResultAccessPolicy::isAccessible)
                .map(this::toView)
                .toList();
    }

    @PreAuthorize("isAuthenticated()")
    @QueryMapping
    public List<ResultView> resultsBySpecimen(@Argument String specimenBarcode) {
        return resultRepository.findBySpecimen_Barcode(specimenBarcode)
                .filter(ResultAccessPolicy::isAccessible)
                .map(this::toView)
                .map(List::of)
                .orElse(List.of());
    }

    private ResultView toView(Result result) {
        List<ResultVersion> versions = resultVersionRepository.findByResultOrderByVersionNumberAsc(result);
        List<ResultVersionView> historyViews = versions.stream()
                .map(v -> new ResultVersionView(
                        v.getVersionNumber(),
                        v.getValue(),
                        v.getReason(),
                        DateTimeFormatter.ISO_INSTANT.format(v.getRecordedAt()),
                        null))
                .toList();

        return new ResultView(
                String.valueOf(result.getId()),
                result.getSpecimen().getOrder().getOrderNumber(),
                result.getSpecimen().getBarcode(),
                result.getSpecimen().getOrder().getTestDefinition().getTestCode(),
                result.getSpecimen().getOrder().getTestDefinition().getTestName(),
                result.getCurrentValue(),
                result.getUnit(),
                result.getState().name(),
                result.isAmended(),
                result.getVerifiedByUsername(),
                result.getReleasedAt() != null ? DateTimeFormatter.ISO_INSTANT.format(result.getReleasedAt()) : null,
                historyViews);
    }

    public record ResultView(
            String id,
            String orderNumber,
            String specimenBarcode,
            String testCode,
            String testName,
            String value,
            String unit,
            String status,
            boolean amended,
            String verifiedBy,
            String releasedAt,
            List<ResultVersionView> history) {
    }

    public record ResultVersionView(
            int versionNumber,
            String value,
            String reason,
            String recordedAt,
            Integer supersededBy) {
    }
}
