package com.kabul.labworkflow.service;

import com.kabul.labworkflow.domain.Result;
import com.kabul.labworkflow.domain.ResultVersion;
import com.kabul.labworkflow.exception.UnknownSpecimenOrOrderException;
import com.kabul.labworkflow.repository.ResultRepository;
import com.kabul.labworkflow.repository.ResultVersionRepository;
import lombok.RequiredArgsConstructor;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Generates a simple, self-contained PDF report for a released (or
 * amended) result, using Apache PDFBox - no external template engine or
 * network call required. Includes the correction history and the RSA
 * signature captured at release time, so the PDF itself carries the
 * non-repudiation evidence described in {@link SignatureAndAuditNote}.
 */
@Service
@RequiredArgsConstructor
public class PdfReportService {

    private static final DateTimeFormatter FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'").withZone(ZoneOffset.UTC);
    private static final float MARGIN = 50;
    private static final float LEADING = 16;

    private final ResultRepository resultRepository;
    private final ResultVersionRepository resultVersionRepository;

    /** Marker type referenced only in Javadoc above; no runtime behavior. */
    private interface SignatureAndAuditNote {
    }

    public byte[] generateReport(Long resultId) {
        Result result = resultRepository.findById(resultId)
                .orElseThrow(() -> new UnknownSpecimenOrOrderException("Unknown result id: " + resultId));
        // REQ-4.8.2, enforced consistently across every read surface: a
        // pending/QC-failed result may never be exported, PDF included.
        ResultAccessPolicy.requireAccessible(result);
        List<ResultVersion> history = resultVersionRepository.findByResultOrderByVersionNumberAsc(result);

        try (PDDocument document = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.A4);
            document.addPage(page);

            try (PDPageContentStream cs = new PDPageContentStream(document, page)) {
                float y = page.getMediaBox().getHeight() - MARGIN;
                var titleFont = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
                var bodyFont = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
                var italicFont = new PDType1Font(Standard14Fonts.FontName.HELVETICA_OBLIQUE);

                y = writeLine(cs, titleFont, 16, MARGIN, y, "Laboratory Result Report");
                y = writeLine(cs, italicFont, 10, MARGIN, y,
                        "Secure Diagnostic Laboratory Workflow and Analyzer Integration System");
                y -= LEADING / 2;

                y = writeLine(cs, bodyFont, 11, MARGIN, y,
                        "Order Number:    " + result.getSpecimen().getOrder().getOrderNumber());
                y = writeLine(cs, bodyFont, 11, MARGIN, y,
                        "Specimen Barcode: " + result.getSpecimen().getBarcode());
                y = writeLine(cs, bodyFont, 11, MARGIN, y,
                        "Test:            " + result.getSpecimen().getOrder().getTestDefinition().getTestName()
                                + " (" + result.getSpecimen().getOrder().getTestDefinition().getTestCode() + ")");
                y = writeLine(cs, bodyFont, 11, MARGIN, y,
                        "Patient Ref.:    " + result.getSpecimen().getOrder().getPatientReference());
                y = writeLine(cs, bodyFont, 11, MARGIN, y,
                        "Ordering Clinician: " + result.getSpecimen().getOrder().getOrderingClinician());
                y -= LEADING / 2;

                y = writeLine(cs, titleFont, 12, MARGIN, y, "Current Result");
                y = writeLine(cs, bodyFont, 11, MARGIN, y,
                        "Value:           " + result.getCurrentValue() + " " + nullToEmpty(result.getUnit()));
                y = writeLine(cs, bodyFont, 11, MARGIN, y, "Status:          " + result.getState());
                y = writeLine(cs, bodyFont, 11, MARGIN, y,
                        "Verified By:     " + nullToEmpty(result.getVerifiedByUsername())
                                + (result.getVerifiedAt() != null ? " at " + FMT.format(result.getVerifiedAt()) : ""));
                y = writeLine(cs, bodyFont, 11, MARGIN, y,
                        "Released At:     " + (result.getReleasedAt() != null ? FMT.format(result.getReleasedAt()) : "N/A"));
                y = writeLine(cs, bodyFont, 9, MARGIN, y,
                        "Release Signature (RSA-SHA256, Base64, truncated): "
                                + truncate(result.getReleaseSignature()));
                y -= LEADING / 2;

                y = writeLine(cs, titleFont, 12, MARGIN, y, "Correction History");
                if (history.isEmpty()) {
                    y = writeLine(cs, bodyFont, 10, MARGIN, y, "No corrections recorded.");
                } else {
                    for (ResultVersion v : history) {
                        y = writeLine(cs, bodyFont, 10, MARGIN, y,
                                "v" + v.getVersionNumber() + "  " + v.getValue()
                                        + "  by " + v.getRecordedByUsername()
                                        + "  at " + FMT.format(v.getRecordedAt())
                                        + (v.getReason() != null ? "  (" + v.getReason() + ")" : ""));
                        if (y < MARGIN + 40) {
                            break; // course-demo report is a single page; truncate gracefully
                        }
                    }
                }

                y -= LEADING;
                writeLine(cs, italicFont, 8, MARGIN, y,
                        "Generated " + FMT.format(java.time.Instant.now())
                                + " - this report reflects the system's record at generation time.");
            }

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            document.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Failed to generate PDF report for result " + resultId, e);
        }
    }

    private float writeLine(PDPageContentStream cs, PDType1Font font, float size,
                             float x, float y, String text) throws IOException {
        cs.beginText();
        cs.setFont(font, size);
        cs.newLineAtOffset(x, y);
        cs.showText(sanitize(text));
        cs.endText();
        return y - LEADING;
    }

    private String sanitize(String text) {
        // WinAnsiEncoding (PDFBox's Standard14Fonts default) cannot encode
        // arbitrary Unicode; strip anything outside the printable ASCII
        // range so a stray character never throws mid-report.
        return text.replaceAll("[^\\x20-\\x7E]", "?");
    }

    private String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private String truncate(String value) {
        if (value == null) {
            return "N/A";
        }
        return value.length() <= 60 ? value : value.substring(0, 60) + "...";
    }
}
