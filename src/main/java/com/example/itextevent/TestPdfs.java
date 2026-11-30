package com.example.itextevent;

import com.itextpdf.forms.PdfAcroForm;
import com.itextpdf.forms.fields.PdfFormField;
import com.itextpdf.forms.fields.TextFormFieldBuilder;
import com.itextpdf.kernel.geom.PageSize;
import com.itextpdf.kernel.geom.Rectangle;
import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfWriter;
import com.itextpdf.layout.Document;
import com.itextpdf.layout.element.AreaBreak;
import com.itextpdf.layout.element.Paragraph;

import java.io.IOException;
import java.nio.file.Path;

/** Generates synthetic test PDFs (no customer data). */
final class TestPdfs {
    private TestPdfs() {
    }

    static void form(Path dest) throws IOException {
        try (PdfDocument pdf = new PdfDocument(new PdfWriter(dest.toString()))) {
            pdf.addNewPage(PageSize.A4);
            PdfAcroForm form = PdfAcroForm.getAcroForm(pdf, true);
            PdfFormField f1 = new TextFormFieldBuilder(pdf, "field_a")
                    .setWidgetRectangle(new Rectangle(50, 700, 200, 20)).createText();
            f1.setValue("dummy-a");
            PdfFormField f2 = new TextFormFieldBuilder(pdf, "field_b")
                    .setWidgetRectangle(new Rectangle(50, 650, 200, 20)).createText();
            f2.setValue("dummy-b");
            form.addField(f1);
            form.addField(f2);
        }
    }

    static void pages(Path dest, int pages, String label) throws IOException {
        try (PdfDocument pdf = new PdfDocument(new PdfWriter(dest.toString()));
             Document doc = new Document(pdf)) {
            for (int i = 1; i <= pages; i++) {
                if (i > 1) {
                    doc.add(new AreaBreak());
                }
                doc.add(new Paragraph(label + " page " + i));
            }
        }
    }

    static void sweepSource(Path dest) throws IOException {
        try (PdfDocument pdf = new PdfDocument(new PdfWriter(dest.toString()));
             Document doc = new Document(pdf)) {
            doc.add(new Paragraph("Synthetic text. REDACTME-0000 must be removed."));
        }
    }
}
