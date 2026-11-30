package com.example.itextevent;

import com.itextpdf.commons.actions.EventManager;
import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfReader;
import com.itextpdf.kernel.pdf.PdfVersion;
import com.itextpdf.kernel.pdf.PdfWriter;

/** PdfDocument subclass that fires custom-read / custom-write events from open(PdfVersion). */
public class EventAwarePdfDocument extends PdfDocument {

    public EventAwarePdfDocument(PdfReader reader) {
        super(reader);
    }

    public EventAwarePdfDocument(PdfWriter writer) {
        super(writer);
    }

    public EventAwarePdfDocument(PdfReader reader, PdfWriter writer) {
        super(reader, writer);
    }

    @Override
    protected void open(PdfVersion newPdfVersion) {
        super.open(newPdfVersion);
        // NOTE: called from the PdfDocument constructor -> do not rely on subclass fields here.
        Long id = getDocumentIdWrapper() == null ? null : getDocumentIdWrapper().getId();
        if (getReader() != null) {
            EventManager.getInstance().onEvent(new CustomPdfDocumentEvent("read", getClass().getName(), id));
        }
        if (getWriter() != null) {
            EventManager.getInstance().onEvent(new CustomPdfDocumentEvent("write", getClass().getName(), id));
        }
    }
}
