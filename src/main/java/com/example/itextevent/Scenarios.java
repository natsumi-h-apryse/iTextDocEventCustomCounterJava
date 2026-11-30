package com.example.itextevent;

import com.itextpdf.commons.actions.contexts.IMetaInfo;
import com.itextpdf.forms.PdfAcroForm;
import com.itextpdf.html2pdf.HtmlConverter;
import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfReader;
import com.itextpdf.kernel.pdf.PdfWriter;
import com.itextpdf.kernel.utils.PageRange;
import com.itextpdf.kernel.utils.PdfMerger;
import com.itextpdf.kernel.utils.PdfSplitter;
import com.itextpdf.layout.Document;
import com.itextpdf.layout.element.Paragraph;
import com.itextpdf.pdfcleanup.PdfCleaner;
import com.itextpdf.pdfcleanup.autosweep.RegexBasedCleanupStrategy;

import java.io.ByteArrayOutputStream;
import java.io.UncheckedIOException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

final class Scenarios {
    interface Body {
        void run() throws Exception;
    }

    private final PdfEventLogger log;
    private final Path dir;
    private final Map<String, String> status = new LinkedHashMap<>();

    Scenarios(PdfEventLogger log, Path dir) {
        this.log = log;
        this.dir = dir;
    }

    Map<String, String> status() {
        return status;
    }

    private Path p(String name) {
        return dir.resolve(name);
    }

    void run(String name, Body body) {
        log.marker("START", name, null);
        Map<String, Object> end = new LinkedHashMap<>();
        try {
            body.run();
            end.put("result", "OK");
            status.put(name, "OK");
        } catch (Throwable t) {
            end.put("result", "FAILED");
            end.put("error", t.getClass().getName() + ": " + t.getMessage());
            status.put(name, "FAILED: " + t.getClass().getSimpleName() + ": " + t.getMessage());
        }
        log.marker("END", name, end);
    }

    private void docInfo(String scenario, String role, PdfDocument d) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("role", role);
        m.put("documentClass", d.getClass().getName());
        m.put("documentId", d.getDocumentIdWrapper() == null ? null : d.getDocumentIdWrapper().getId());
        log.info(scenario, m);
    }

    // ------------------------------------------------------------------ setup
    void setup() {
        run("setup:generate-test-pdfs", () -> {
            TestPdfs.form(p("in-form.pdf"));
            TestPdfs.pages(p("in-2pages.pdf"), 2, "split-source");
            TestPdfs.pages(p("in-4pages.pdf"), 4, "split-source-4");
            TestPdfs.pages(p("in-merge-1.pdf"), 1, "merge-source-1");
            TestPdfs.pages(p("in-merge-2.pdf"), 1, "merge-source-2");
            TestPdfs.sweepSource(p("in-sweep.pdf"));
        });
    }

    // ------------------------------------------------------------------ a. direct PdfDocument
    void a1ReadForm() {
        String s = "a1:read-form-fields";
        run(s, () -> {
            try (PdfDocument pdf = new PdfDocument(new PdfReader(p("in-form.pdf").toString()))) {
                docInfo(s, "reader", pdf);
                PdfAcroForm form = PdfAcroForm.getAcroForm(pdf, false);
                Map<String, Object> m = new LinkedHashMap<>();
                // only the number of fields is logged, not names/values
                m.put("formFieldCount", form == null ? 0 : form.getAllFormFields().size());
                log.info(s, m);
            }
        });
    }

    void a2Create() {
        String s = "a2:create-new-pdf";
        run(s, () -> {
            try (PdfDocument pdf = new PdfDocument(new PdfWriter(p("out-a2-new.pdf").toString()));
                 Document doc = new Document(pdf)) {
                docInfo(s, "writer", pdf);
                doc.add(new Paragraph("synthetic content"));
            }
        });
    }

    void a3Stamp() {
        String s = "a3:read-edit-save-same-instance";
        run(s, () -> {
            try (PdfDocument pdf = new PdfDocument(new PdfReader(p("in-2pages.pdf").toString()),
                    new PdfWriter(p("out-a3-stamped.pdf").toString()))) {
                docInfo(s, "reader+writer", pdf);
                pdf.addNewPage();
            }
        });
    }

    // ------------------------------------------------------------------ b. Splitter / Merger
    /** Splitter whose output writers go to files. It is the only overridable hook (protected getNextPdfWriter). */
    private PdfSplitter fileSplitter(PdfDocument src, String prefix) {
        return new PdfSplitter(src) {
            private int n;

            @Override
            protected PdfWriter getNextPdfWriter(PageRange range) {
                try {
                    return new PdfWriter(p(prefix + "-" + (++n) + ".pdf").toString());
                } catch (java.io.IOException e) {
                    throw new UncheckedIOException(e);
                }
            }
        };
    }

    void b1Split(String s, boolean subclassInput, IMetaInfo metaInfo) {
        run(s, () -> {
            PdfReader reader = new PdfReader(p("in-2pages.pdf").toString());
            try (PdfDocument src = subclassInput ? new EventAwarePdfDocument(reader) : new PdfDocument(reader)) {
                docInfo(s, "split-input(user-created)", src);
                PdfSplitter splitter = fileSplitter(src, "out-" + s.replace(':', '_'));
                if (metaInfo != null) {
                    splitter.setEventCountingMetaInfo(metaInfo);
                }
                AtomicInteger outputs = new AtomicInteger();
                splitter.splitByPageCount(1, (doc, range) -> {
                    // the output PdfDocument is created inside PdfSplitter; we only observe & close it
                    docInfo(s, "split-output(created-by-PdfSplitter)#" + outputs.incrementAndGet(), doc);
                    doc.close();
                });
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("splitOutputs", outputs.get());
                log.info(s, m);
            }
        });
    }

    void b2Merge(String s, boolean subclass) {
        run(s, () -> {
            PdfWriter w = new PdfWriter(p("out-" + s.replace(':', '_') + ".pdf").toString());
            PdfDocument dest = subclass ? new EventAwarePdfDocument(w) : new PdfDocument(w);
            docInfo(s, "merge-destination(user-created)", dest);
            PdfMerger merger = new PdfMerger(dest);
            for (String in : List.of("in-merge-1.pdf", "in-merge-2.pdf")) {
                PdfReader r = new PdfReader(p(in).toString());
                PdfDocument src = subclass ? new EventAwarePdfDocument(r) : new PdfDocument(r);
                docInfo(s, "merge-source(user-created)", src);
                merger.merge(src, 1, src.getNumberOfPages());
                src.close();
            }
            merger.close();
        });
    }


    /** "Merge A into B": B is opened in stamping mode (reader+writer, ONE instance) as destination, A is the source. */
    void b3MergeAIntoB() {
        String s = "b3:PdfMerger-A-into-B(dest=B reader+writer, src=A)";
        run(s, () -> {
            PdfDocument destB = new PdfDocument(new PdfReader(p("in-merge-2.pdf").toString()),
                    new PdfWriter(p("out-b3-A-into-B.pdf").toString()));
            docInfo(s, "merge-destination B (reader+writer, user-created)", destB);
            PdfMerger merger = new PdfMerger(destB);
            PdfDocument srcA = new PdfDocument(new PdfReader(p("in-merge-1.pdf").toString()));
            docInfo(s, "merge-source A (user-created)", srcA);
            merger.merge(srcA, 1, srcA.getNumberOfPages());
            srcA.close();
            merger.close();
            try (PdfDocument check = new PdfDocument(new PdfReader(p("out-b3-A-into-B.pdf").toString()))) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("verify_outputPages(not counted in this scenario's expectation)", check.getNumberOfPages());
                log.info(s, m);
            }
        });
    }

    /** KB Example 4 code as literally written: new PdfMerger(new PdfDocument(new PdfReader(X))).merge(new PdfDocument(new PdfWriter(Y)), 1, 2) */
    void b4KbLiteral() {
        String s = "b4:KB-Example4-literal-code";
        run(s, () -> {
            PdfMerger merge = new PdfMerger(new PdfDocument(new PdfReader(p("in-2pages.pdf").toString())));
            merge.merge(new PdfDocument(new PdfWriter(p("out-b4-kb-literal.pdf").toString())), 1, 2);
            merge.close();
        });
    }


    /** User-provided pattern: splitByPageCount(maxPageCount=2); source PdfDocument is never closed by user code. */
    void b5SplitPerTwoPages(String s, String src) {
        run(s, () -> {
            AtomicInteger outputs = new AtomicInteger();
            PdfDocument source = new PdfDocument(new PdfReader(p(src).toString()));
            docInfo(s, "split-input(user-created) pages=" + source.getNumberOfPages(), source);
            fileSplitter(source, "out-" + s.replace(':', '_')).splitByPageCount(2, (doc, range) -> {
                docInfo(s, "split-output(created-by-PdfSplitter)#" + outputs.incrementAndGet() + " range=" + range, doc);
                doc.close();
            });
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("splitOutputs", outputs.get());
            log.info(s, m);
        });
    }

    // ------------------------------------------------------------------ c. add-ons
    void c1Html() {
        String s = "c1:pdfHTML-convertToPdf";
        run(s, () -> HtmlConverter.convertToPdf("<html><body><p>synthetic html</p></body></html>",
                Files.newOutputStream(p("out-c1-html.pdf"))));
    }

    void c2Sweep() {
        String s = "c2:pdfSweep-autoSweep";
        run(s, () -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("kbClass_com.itextpdf.pdfcleanup.autosweep.PdfAutoSweep_exists",
                    classExists("com.itextpdf.pdfcleanup.autosweep.PdfAutoSweep"));
            m.put("usedApi", "PdfCleaner.autoSweepCleanUp(PdfDocument, RegexBasedCleanupStrategy)");
            log.info(s, m);
            try (PdfDocument pdf = new PdfDocument(new PdfReader(p("in-sweep.pdf").toString()),
                    new PdfWriter(p("out-c2-swept.pdf").toString()))) {
                docInfo(s, "reader+writer", pdf);
                PdfCleaner.autoSweepCleanUp(pdf, new RegexBasedCleanupStrategy("REDACTME-\\d{4}"));
            }
        });
    }

    // ------------------------------------------------------------------ 3. subclass approach
    void s3UserCreated() {
        String s = "s3a:subclass-user-created(read/write/stamp)";
        run(s, () -> {
            try (PdfDocument d = new EventAwarePdfDocument(new PdfReader(p("in-form.pdf").toString()))) {
                docInfo(s, "subclass-reader", d);
            }
            try (PdfDocument d = new EventAwarePdfDocument(new PdfWriter(p("out-s3-new.pdf").toString()))) {
                docInfo(s, "subclass-writer", d);
                d.addNewPage();
            }
            try (PdfDocument d = new EventAwarePdfDocument(new PdfReader(p("in-2pages.pdf").toString()),
                    new PdfWriter(p("out-s3-stamped.pdf").toString()))) {
                docInfo(s, "subclass-reader+writer", d);
            }
        });
    }

    void s3SplitterHooks() {
        String s = "s3b:can-PdfSplitter-output-class-be-replaced";
        run(s, () -> {
            Map<String, Object> m = new LinkedHashMap<>();
            for (Method meth : PdfSplitter.class.getDeclaredMethods()) {
                if (meth.getReturnType() == PdfDocument.class || meth.getReturnType() == PdfWriter.class) {
                    m.put(meth.getName() + "(" + meth.getParameterCount() + " args)", Modifier.toString(meth.getModifiers()));
                }
            }
            List<String> mergerCtorsOfPdfDocument = new ArrayList<>();
            for (Method meth : PdfMerger.class.getDeclaredMethods()) {
                if (meth.getReturnType() == PdfDocument.class) {
                    mergerCtorsOfPdfDocument.add(meth.getName() + " " + Modifier.toString(meth.getModifiers()));
                }
            }
            m.put("PdfMerger_methods_returning_PdfDocument", mergerCtorsOfPdfDocument);
            log.info(s, m);
        });
    }

    // ------------------------------------------------------------------ extra: threads / handler failure
    void d1MultiThread() {
        String s = "d1:multi-thread-4x-create";
        run(s, () -> {
            ExecutorService pool = Executors.newFixedThreadPool(4, r -> {
                Thread t = new Thread(r);
                t.setName("poc-worker-" + t.getId());
                return t;
            });
            try {
                List<Future<?>> fs = new ArrayList<>();
                for (int i = 0; i < 4; i++) {
                    fs.add(pool.submit(() -> {
                        log.bindThread(s);
                        try (PdfDocument pdf = new PdfDocument(new PdfWriter(new ByteArrayOutputStream()))) {
                            pdf.addNewPage();
                        } finally {
                            log.unbindThread();
                        }
                        return null;
                    }));
                }
                for (Future<?> f : fs) {
                    f.get();
                }
            } finally {
                pool.shutdown();
            }
        });
    }

    void e1HandlerFailure() {
        String s = "e1:handler-exception-does-not-stop-processing";
        run(s, () -> {
            log.injectFailures(1);
            Path out = p("out-e1.pdf");
            try (PdfDocument pdf = new PdfDocument(new PdfWriter(out.toString()))) {
                pdf.addNewPage();
            }
            log.injectFailures(0);
            try (PdfDocument check = new PdfDocument(new PdfReader(out.toString()))) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("outputReadableAfterHandlerError", true);
                m.put("outputPages", check.getNumberOfPages());
                log.info(s, m);
            }
        });
    }

    private static boolean classExists(String n) {
        try {
            Class.forName(n);
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

    /** Custom meta info passed to PdfSplitter#setEventCountingMetaInfo to see whether it surfaces in events. */
    static final class PocMetaInfo implements IMetaInfo {
    }
}
