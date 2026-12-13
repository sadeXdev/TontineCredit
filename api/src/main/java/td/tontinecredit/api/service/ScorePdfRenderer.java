package td.tontinecredit.api.service;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.ColumnText;
import com.lowagie.text.pdf.PdfContentByte;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import java.io.ByteArrayOutputStream;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;
import td.tontinecredit.api.scoring.ScoreLabels;

@Component
public class ScorePdfRenderer {

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    public byte[] render(String fullName, int score, String band, String confidence, int cycles,
                         LocalDateTime issuedAt, LocalDateTime expiresAt, String url, UUID reportId) {
        try {
            Document doc = new Document(PageSize.A4, 56, 56, 64, 56);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            PdfWriter writer = PdfWriter.getInstance(doc, out);
            doc.open();

            Font title = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 20);
            Font label = FontFactory.getFont(FontFactory.HELVETICA, 10);
            Font text = FontFactory.getFont(FontFactory.HELVETICA, 12);
            Font bold = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 12);
            Font big = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 54);
            Font small = FontFactory.getFont(FontFactory.HELVETICA, 8);

            doc.add(new Paragraph("Rapport de score TontineCredit", title));
            doc.add(new Paragraph(" "));
            doc.add(new Paragraph("Titulaire", label));
            doc.add(new Paragraph(fullName, bold));
            doc.add(new Paragraph(" "));

            Paragraph scoreLine = new Paragraph(score + " / 850", big);
            scoreLine.setAlignment(Element.ALIGN_CENTER);
            doc.add(scoreLine);

            Paragraph bandLine = new Paragraph(
                    "Niveau : " + ScoreLabels.band(band) + "   |   Fiabilité : "
                    + ScoreLabels.confidence(confidence) + "   |   Cycles qualifiants : " + cycles, text);
            bandLine.setAlignment(Element.ALIGN_CENTER);
            doc.add(bandLine);

            Paragraph issued = new Paragraph("Score calculé le " + issuedAt.format(DATE_TIME), label);
            issued.setAlignment(Element.ALIGN_CENTER);
            doc.add(issued);
            doc.add(new Paragraph(" "));

            // The box that explains paper versus QR
            PdfPTable box = new PdfPTable(1);
            box.setWidthPercentage(100);
            PdfPCell cell = new PdfPCell(new Phrase(
                    "Le score imprimé ci-dessus est celui du " + issuedAt.format(DATE_TIME) + ". "
                    + "Le code QR ci-dessous ouvre le score ACTUEL, mis à jour en temps réel, "
                    + "jusqu'au " + expiresAt.format(DATE) + ". "
                    + "En cas de différence, le score en ligne fait foi.", text));
            cell.setPadding(10);
            box.addCell(cell);
            doc.add(box);

            // QR code, drawn as vector squares so it prints sharp
            float size = 200;
            float x = (PageSize.A4.getWidth() - size) / 2;
            float y = 190;
            PdfContentByte cb = writer.getDirectContent();
            drawQr(cb, url, x, y, size);

            ColumnText.showTextAligned(cb, Element.ALIGN_CENTER,
                    new Phrase("Scannez pour voir le score actuel", label),
                    PageSize.A4.getWidth() / 2, y - 14, 0);
            ColumnText.showTextAligned(cb, Element.ALIGN_CENTER,
                    new Phrase(url, small), PageSize.A4.getWidth() / 2, y - 28, 0);
            ColumnText.showTextAligned(cb, Element.ALIGN_CENTER,
                    new Phrase("Valable jusqu'au " + expiresAt.format(DATE)
                            + ". Ce rapport n'est pas une garantie de crédit.", small),
                    PageSize.A4.getWidth() / 2, 96, 0);
            ColumnText.showTextAligned(cb, Element.ALIGN_CENTER,
                    new Phrase("Réf. " + reportId.toString().substring(0, 8), small),
                    PageSize.A4.getWidth() / 2, 84, 0);

            doc.close();
            return out.toByteArray();
        } catch (DocumentException | WriterException e) {
            throw new IllegalStateException("PDF generation failed", e);
        }
    }

    private void drawQr(PdfContentByte cb, String url, float x, float y, float size)
            throws WriterException {
        Map<EncodeHintType, Object> hints = Map.of(
                EncodeHintType.MARGIN, 0,
                EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M);
        BitMatrix m = new QRCodeWriter().encode(url, BarcodeFormat.QR_CODE, 0, 0, hints);
        int n = m.getWidth();
        float quiet = 4;                                   // white border, in modules
        float module = size / (n + 2 * quiet);

        cb.saveState();
        cb.setGrayFill(1f);
        cb.rectangle(x, y, size, size);
        cb.fill();
        cb.setGrayFill(0f);
        for (int row = 0; row < n; row++) {
            for (int col = 0; col < n; col++) {
                if (m.get(col, row)) {
                    cb.rectangle(x + (quiet + col) * module,
                                 y + size - (quiet + row + 1) * module, module, module);
                }
            }
        }
        cb.fill();
        cb.restoreState();
    }
}