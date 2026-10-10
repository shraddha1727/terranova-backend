package com.terranova.service;

import com.lowagie.text.Chunk;
import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.BaseFont;
import com.lowagie.text.pdf.PdfContentByte;
import com.lowagie.text.pdf.PdfGState;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import com.terranova.dto.response.ChargingSessionResponse;
import com.terranova.exception.BadRequestException;
import com.terranova.model.Booking;
import com.terranova.model.Payment;
import com.terranova.model.PaymentStatus;
import com.terranova.model.Station;
import com.terranova.model.User;
import com.terranova.repository.PaymentRepository;
import com.terranova.repository.StationRepository;
import com.terranova.repository.UserRepository;
import com.terranova.security.AuthUser;
import com.terranova.util.MoneyUtils;
import org.springframework.stereotype.Service;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.time.format.DateTimeFormatter;
import java.util.EnumSet;
import java.util.Locale;

/**
 * Generates a GST tax invoice PDF (OpenPDF) for a paid or refunded booking.
 * Amounts are GST-inclusive: taxable value = total / 1.18, split equally into CGST 9% + SGST 9%.
 */
@Service
public class InvoiceService {

    public static final double GST_RATE = 0.18;

    private static final Color BRAND = new Color(15, 118, 110);
    private static final Color BRAND_LIGHT = new Color(230, 244, 242);
    private static final Color GREY = new Color(107, 114, 128);
    private static final Color BORDER = new Color(229, 231, 235);
    private static final Color RED = new Color(220, 38, 38);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm", Locale.ENGLISH);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH);

    private static final Font H_BRAND = new Font(Font.HELVETICA, 24, Font.BOLD, BRAND);
    private static final Font H_TITLE = new Font(Font.HELVETICA, 16, Font.BOLD, Color.DARK_GRAY);
    private static final Font LABEL = new Font(Font.HELVETICA, 8, Font.BOLD, GREY);
    private static final Font TEXT = new Font(Font.HELVETICA, 10, Font.NORMAL, Color.BLACK);
    private static final Font TEXT_BOLD = new Font(Font.HELVETICA, 10, Font.BOLD, Color.BLACK);
    private static final Font SMALL = new Font(Font.HELVETICA, 8, Font.NORMAL, GREY);
    private static final Font TH = new Font(Font.HELVETICA, 9, Font.BOLD, Color.WHITE);
    private static final Font TOTAL = new Font(Font.HELVETICA, 12, Font.BOLD, BRAND);

    private final BookingService bookingService;
    private final PaymentRepository paymentRepository;
    private final StationRepository stationRepository;
    private final UserRepository userRepository;
    private final ChargingSessionCalculator calculator;

    public InvoiceService(BookingService bookingService, PaymentRepository paymentRepository,
                          StationRepository stationRepository, UserRepository userRepository,
                          ChargingSessionCalculator calculator) {
        this.bookingService = bookingService;
        this.paymentRepository = paymentRepository;
        this.stationRepository = stationRepository;
        this.userRepository = userRepository;
        this.calculator = calculator;
    }

    public record Invoice(String fileName, byte[] pdf) {
    }

    public static String invoiceNumber(String bookingId) {
        String shortId = bookingId.length() > 8 ? bookingId.substring(bookingId.length() - 8) : bookingId;
        return "TNV-INV-" + shortId.toUpperCase(Locale.ROOT);
    }

    public Invoice generate(AuthUser user, String bookingId) {
        Booking booking = bookingService.getOwned(user, bookingId);
        Payment payment = paymentRepository.findFirstByBookingIdAndStatusInOrderByPaymentDateDesc(
                        booking.getId(), EnumSet.of(PaymentStatus.SUCCESS, PaymentStatus.REFUNDED))
                .orElseThrow(() -> new BadRequestException("Invoice is available only for paid bookings"));
        Station station = stationRepository.findById(booking.getStationId()).orElse(null);
        User customer = userRepository.findById(booking.getUserId()).orElse(null);
        String number = invoiceNumber(booking.getId());
        return new Invoice(number + ".pdf", render(number, booking, payment, station, customer));
    }

    private byte[] render(String number, Booking b, Payment p, Station station, User customer) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4, 40, 40, 36, 50);
        try {
            PdfWriter writer = PdfWriter.getInstance(doc, out);
            doc.addTitle("Invoice " + number);
            doc.addAuthor("Terranova");
            doc.open();
            boolean refunded = p.getStatus() == PaymentStatus.REFUNDED;

            header(doc, number, p, refunded);
            parties(doc, b, customer);
            chargingDetails(doc, b, station);
            charges(doc, b);
            paymentDetails(doc, p, refunded);
            footer(doc);

            if (refunded) {
                watermark(writer, "REFUNDED");
            }
            doc.close();
        } catch (DocumentException e) {
            throw new IllegalStateException("Could not generate invoice PDF", e);
        }
        return out.toByteArray();
    }

    // ------------------------------------------------------------------ sections

    private void header(Document doc, String number, Payment p, boolean refunded) throws DocumentException {
        PdfPTable t = new PdfPTable(new float[]{3, 2});
        t.setWidthPercentage(100);
        PdfPCell left = new PdfPCell();
        left.setBorder(Rectangle.NO_BORDER);
        left.addElement(new Paragraph("TERRANOVA", H_BRAND));
        left.addElement(new Paragraph("Smart EV Charging & Station Management", SMALL));
        left.addElement(new Paragraph("Terranova Mobility Services, Mumbai, Maharashtra, India", SMALL));
        left.addElement(new Paragraph("support@terranova.com", SMALL));
        t.addCell(left);

        PdfPCell right = new PdfPCell();
        right.setBorder(Rectangle.NO_BORDER);
        Paragraph title = new Paragraph("TAX INVOICE", H_TITLE);
        title.setAlignment(Element.ALIGN_RIGHT);
        right.addElement(title);
        right.addElement(rightLine("Invoice No: ", number));
        right.addElement(rightLine("Invoice Date: ", p.getPaymentDate() == null ? "-" : p.getPaymentDate().format(DATE)));
        Paragraph status = new Paragraph(refunded ? "REFUNDED" : "PAID",
                new Font(Font.HELVETICA, 11, Font.BOLD, refunded ? RED : BRAND));
        status.setAlignment(Element.ALIGN_RIGHT);
        right.addElement(status);
        t.addCell(right);
        doc.add(t);

        PdfPTable bar = new PdfPTable(1);
        bar.setWidthPercentage(100);
        bar.setSpacingBefore(8);
        PdfPCell line = new PdfPCell(new Phrase(" "));
        line.setFixedHeight(3);
        line.setBackgroundColor(BRAND);
        line.setBorder(Rectangle.NO_BORDER);
        bar.addCell(line);
        doc.add(bar);
    }

    private Paragraph rightLine(String label, String value) {
        Paragraph para = new Paragraph();
        para.add(new Chunk(label, SMALL));
        para.add(new Chunk(value, TEXT_BOLD));
        para.setAlignment(Element.ALIGN_RIGHT);
        return para;
    }

    private void parties(Document doc, Booking b, User customer) throws DocumentException {
        PdfPTable t = new PdfPTable(2);
        t.setWidthPercentage(100);
        t.setSpacingBefore(14);
        PdfPCell billTo = box("BILLED TO");
        billTo.addElement(new Paragraph(b.getUserName(), TEXT_BOLD));
        billTo.addElement(new Paragraph(b.getUserEmail(), TEXT));
        if (customer != null && customer.getPhone() != null) {
            billTo.addElement(new Paragraph("Phone: " + customer.getPhone(), TEXT));
        }
        if (customer != null && customer.getVehicleType() != null) {
            billTo.addElement(new Paragraph("Vehicle: " + customer.getVehicleType(), TEXT));
        }
        t.addCell(billTo);

        PdfPCell booking = box("BOOKING");
        booking.addElement(new Paragraph("Booking ID: " + b.getId(), TEXT));
        booking.addElement(new Paragraph("Booked on: " + (b.getCreatedAt() == null ? "-" : b.getCreatedAt().format(DATE_TIME)), TEXT));
        booking.addElement(new Paragraph("Booking status: " + b.getStatus(), TEXT));
        t.addCell(booking);
        doc.add(t);
    }

    private void chargingDetails(Document doc, Booking b, Station station) throws DocumentException {
        doc.add(sectionTitle("Charging details"));
        PdfPTable t = new PdfPTable(new float[]{1.3f, 3});
        t.setWidthPercentage(100);
        row(t, "Station", b.getStationName());
        if (station != null) {
            row(t, "Address", station.getAddress() + ", " + station.getCity());
        }
        row(t, "Charging point", b.getPointNumber() + "  (" + b.getConnectorType() + ")");
        row(t, "Slot", b.getStartTime().format(DATE_TIME) + " - " + b.getEndTime().format(TIME)
                + "  (" + b.getDurationMinutes() + " min)");
        if (b.getCheckedInAt() != null) {
            row(t, "Checked in", b.getCheckedInAt().format(DATE_TIME));
        }
        if (b.getSession() != null) {
            ChargingSessionResponse s = calculator.view(b.getSession());
            row(t, "Energy delivered", String.format(Locale.ROOT, "%.2f kWh  (battery %d%% -> %d%%, %.1f kW charger)",
                    s.energyKwh(), s.startSocPercent(), s.currentSocPercent(), s.powerKw()));
        }
        doc.add(t);
    }

    private void charges(Document doc, Booking b) throws DocumentException {
        doc.add(sectionTitle("Charges"));
        double total = MoneyUtils.round2(b.getAmount());
        double taxable = MoneyUtils.round2(total / (1 + GST_RATE));
        double cgst = MoneyUtils.round2((total - taxable) / 2);
        double sgst = MoneyUtils.round2(total - taxable - cgst);
        double hours = b.getDurationMinutes() / 60.0;

        PdfPTable t = new PdfPTable(new float[]{4, 1.2f, 1.6f, 1.6f});
        t.setWidthPercentage(100);
        for (String h : new String[]{"Description", "Hours", "Rate / hr", "Amount (Rs.)"}) {
            PdfPCell c = new PdfPCell(new Phrase(h, TH));
            c.setBackgroundColor(BRAND);
            c.setPadding(6);
            c.setBorderColor(BRAND);
            c.setHorizontalAlignment(h.startsWith("Desc") ? Element.ALIGN_LEFT : Element.ALIGN_RIGHT);
            t.addCell(c);
        }
        t.addCell(cell("EV charging slot - " + b.getStationName() + " / " + b.getPointNumber(), TEXT, Element.ALIGN_LEFT));
        t.addCell(cell(String.format(Locale.ROOT, "%.2f", hours), TEXT, Element.ALIGN_RIGHT));
        t.addCell(cell(money(taxable / hours), TEXT, Element.ALIGN_RIGHT));
        t.addCell(cell(money(taxable), TEXT, Element.ALIGN_RIGHT));
        totalRow(t, "Taxable value", money(taxable), TEXT);
        totalRow(t, "CGST @ 9%", money(cgst), TEXT);
        totalRow(t, "SGST @ 9%", money(sgst), TEXT);
        totalRow(t, "Total (GST inclusive)", "Rs. " + money(total), TOTAL);
        doc.add(t);
        Paragraph note = new Paragraph("Prices are inclusive of 18% GST (CGST 9% + SGST 9%).", SMALL);
        note.setSpacingBefore(4);
        doc.add(note);
    }

    private void paymentDetails(Document doc, Payment p, boolean refunded) throws DocumentException {
        doc.add(sectionTitle("Payment"));
        PdfPTable t = new PdfPTable(new float[]{1.3f, 3});
        t.setWidthPercentage(100);
        row(t, "Method", String.valueOf(p.getMethod()));
        row(t, "Transaction ref", p.getTransactionRef());
        if (p.getGatewayPaymentId() != null) {
            row(t, "Razorpay payment", p.getGatewayPaymentId());
        }
        row(t, "Paid on", p.getPaymentDate() == null ? "-" : p.getPaymentDate().format(DATE_TIME));
        PdfPCell label = cell("Status", LABEL, Element.ALIGN_LEFT);
        t.addCell(label);
        t.addCell(cell(refunded ? "REFUNDED - this booking was cancelled and the amount refunded" : "PAID",
                new Font(Font.HELVETICA, 10, Font.BOLD, refunded ? RED : BRAND), Element.ALIGN_LEFT));
        doc.add(t);
    }

    private void footer(Document doc) throws DocumentException {
        Paragraph thanks = new Paragraph("Thank you for charging with Terranova!", new Font(Font.HELVETICA, 11, Font.BOLD, BRAND));
        thanks.setAlignment(Element.ALIGN_CENTER);
        thanks.setSpacingBefore(24);
        doc.add(thanks);
        Paragraph legal = new Paragraph("This is a computer-generated invoice and does not require a signature.", SMALL);
        legal.setAlignment(Element.ALIGN_CENTER);
        doc.add(legal);
    }

    private void watermark(PdfWriter writer, String text) {
        try {
            PdfContentByte under = writer.getDirectContentUnder();
            under.saveState();
            PdfGState gs = new PdfGState();
            gs.setFillOpacity(0.12f);
            under.setGState(gs);
            under.beginText();
            under.setColorFill(RED);
            under.setFontAndSize(BaseFont.createFont(BaseFont.HELVETICA_BOLD, BaseFont.WINANSI, false), 96);
            under.showTextAligned(Element.ALIGN_CENTER, text, PageSize.A4.getWidth() / 2, PageSize.A4.getHeight() / 2, 45);
            under.endText();
            under.restoreState();
        } catch (Exception e) {
            // a missing watermark must not prevent the invoice; the REFUNDED label is printed anyway
        }
    }

    // ------------------------------------------------------------------ cell helpers

    private Paragraph sectionTitle(String text) {
        Paragraph p = new Paragraph(text.toUpperCase(Locale.ROOT), new Font(Font.HELVETICA, 10, Font.BOLD, BRAND));
        p.setSpacingBefore(16);
        p.setSpacingAfter(6);
        return p;
    }

    private PdfPCell box(String title) {
        PdfPCell c = new PdfPCell();
        c.setBackgroundColor(BRAND_LIGHT);
        c.setBorderColor(BRAND_LIGHT);
        c.setPadding(10);
        c.addElement(new Paragraph(title, LABEL));
        return c;
    }

    private void row(PdfPTable t, String label, String value) {
        t.addCell(cell(label, LABEL, Element.ALIGN_LEFT));
        t.addCell(cell(value == null ? "-" : value, TEXT, Element.ALIGN_LEFT));
    }

    private PdfPCell cell(String text, Font font, int align) {
        PdfPCell c = new PdfPCell(new Phrase(text, font));
        c.setPadding(6);
        c.setBorderColor(BORDER);
        c.setHorizontalAlignment(align);
        c.setVerticalAlignment(Element.ALIGN_MIDDLE);
        return c;
    }

    private void totalRow(PdfPTable t, String label, String value, Font font) {
        PdfPCell l = cell(label, font == TOTAL ? TEXT_BOLD : TEXT, Element.ALIGN_RIGHT);
        l.setColspan(3);
        PdfPCell v = cell(value, font, Element.ALIGN_RIGHT);
        if (font == TOTAL) {
            l.setBackgroundColor(BRAND_LIGHT);
            v.setBackgroundColor(BRAND_LIGHT);
        }
        t.addCell(l);
        t.addCell(v);
    }

    private static String money(double v) {
        return String.format(Locale.ROOT, "%,.2f", v);
    }
}
