package com.example.itextevent;

import com.itextpdf.commons.actions.IEvent;

/**
 * Custom read/write event fired by {@link EventAwarePdfDocument}.
 * The 7.x KB sample implemented IGenericEvent / used EventCounterHandler; neither exists in iText 9.8.1,
 * so this implements the plain com.itextpdf.commons.actions.IEvent marker interface and is dispatched through
 * EventManager. It intentionally does NOT extend AbstractProductProcessITextEvent, so iText's licensing
 * ProductEventHandler does not treat it as a product (billable) event.
 */
public final class CustomPdfDocumentEvent implements IEvent {
    private final String subtype;
    private final String documentClass;
    private final Long documentId;

    CustomPdfDocumentEvent(String subtype, String documentClass, Long documentId) {
        this.subtype = subtype;
        this.documentClass = documentClass;
        this.documentId = documentId;
    }

    public String getEventType() {
        return "custom-" + subtype;
    }

    public String getDocumentClass() {
        return documentClass;
    }

    public Long getDocumentId() {
        return documentId;
    }
}
