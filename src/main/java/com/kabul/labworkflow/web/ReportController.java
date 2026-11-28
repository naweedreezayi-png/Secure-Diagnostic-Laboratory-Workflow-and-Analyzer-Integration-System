package com.kabul.labworkflow.web;

import com.kabul.labworkflow.service.PdfReportService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Downloadable PDF report for a released/amended result (SRS enhancement:
 * "generate a PDF report automatically for every released result").
 * {@link PdfReportService} enforces both visibility (is this result in a
 * state anyone outside the lab may see) and object-level ownership (does
 * *this* caller own *this* result) via
 * {@link com.kabul.labworkflow.service.ResultAccessPolicy} - a bare
 * {@code resultId} path variable is exactly the shape of request an IDOR
 * attack targets, so authorization is checked per-result, not just
 * per-endpoint.
 */
@RestController
@RequestMapping("/api/v1/results")
@RequiredArgsConstructor
public class ReportController {

    private final PdfReportService pdfReportService;

    @GetMapping(value = "/{resultId}/report.pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> report(@PathVariable Long resultId) {
        byte[] pdf = pdfReportService.generateReport(resultId);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentDisposition(ContentDisposition.attachment()
                .filename("result-" + resultId + "-report.pdf")
                .build());
        return ResponseEntity.ok().headers(headers).contentType(MediaType.APPLICATION_PDF).body(pdf);
    }
}
