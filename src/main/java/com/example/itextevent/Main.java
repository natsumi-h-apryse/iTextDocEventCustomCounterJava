package com.example.itextevent;

import com.itextpdf.commons.actions.EventManager;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

public final class Main {
    private Main() {
    }

    public static void main(String[] args) throws Exception {
        PocConfig cfg = new PocConfig();
        boolean noLicense = List.of(args).contains("--no-license");
        String runId = (noLicense ? "nolicense-" : "trial-")
                + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        Path outDir = cfg.outputDir().resolve(runId);
        Path pdfDir = outDir.resolve("pdf");
        Files.createDirectories(pdfDir);

        try (PdfEventLogger logger = new PdfEventLogger(outDir.resolve("events.jsonl"))) {
            Map<String, Object> lic = noLicense ? Map.of("licenseLoaded", false, "reason", "--no-license")
                    : LicenseLoader.load(cfg.licenseFile());
            logger.info("license", lic);

            EventManager.getInstance().register(logger);
            Map<String, Object> reg = new LinkedHashMap<>();
            reg.put("registered", EventManager.getInstance().isRegistered(logger));
            reg.put("javaVersion", System.getProperty("java.version"));
            reg.put("itextCoreVersion", com.itextpdf.kernel.actions.data.ITextCoreProductData.getInstance().getVersion());
            logger.info("register", reg);

            Scenarios sc = new Scenarios(logger, pdfDir);
            sc.setup();
            sc.a1ReadForm();
            sc.a2Create();
            sc.a3Stamp();
            sc.b1Split("b1:PdfSplitter-2pages-by-1", false, null);
            sc.b1Split("b1m:PdfSplitter-with-setEventCountingMetaInfo", false, new Scenarios.PocMetaInfo());
            sc.b2Merge("b2:PdfMerger-2-sources", false);
            sc.b3MergeAIntoB();
            sc.b4KbLiteral();
            sc.b5SplitPerTwoPages("b5b:split-4pages-by-2(user-code)", "in-4pages.pdf");
            sc.c1Html();
            sc.c2Sweep();
            sc.s3UserCreated();
            sc.b1Split("s3c:subclass-input-to-PdfSplitter", true, null);
            sc.b2Merge("s3d:subclass-docs-given-to-PdfMerger", true);
            sc.s3SplitterHooks();
            sc.d1MultiThread();
            sc.e1HandlerFailure();

            EventManager.getInstance().unregister(logger);
            Files.writeString(outDir.resolve("summary.json"), Json.write(summarize(logger, sc)));
            System.out.println("Output directory: " + outDir.toAbsolutePath());
        }
    }

    private static Map<String, Object> summarize(PdfEventLogger logger, Scenarios sc) {
        Map<String, Map<String, Object>> byScenario = new LinkedHashMap<>();
        for (String s : sc.status().keySet()) {
            byScenario.put(s, new LinkedHashMap<>());
        }
        Map<String, List<Map<String, Object>>> recs = new LinkedHashMap<>();
        for (Map<String, Object> r : logger.eventRecords()) {
            recs.computeIfAbsent(String.valueOf(r.get("scenario")), k -> new ArrayList<>()).add(r);
        }
        for (Map.Entry<String, List<Map<String, Object>>> e : recs.entrySet()) {
            Map<String, Object> m = byScenario.computeIfAbsent(e.getKey(), k -> new LinkedHashMap<>());
            Map<String, Integer> byClass = new TreeMap<>();
            Map<String, Integer> byType = new TreeMap<>();
            TreeSet<Object> seqIds = new TreeSet<>((a, b) -> String.valueOf(a).compareTo(String.valueOf(b)));
            TreeSet<String> products = new TreeSet<>();
            int errors = 0;
            for (Map<String, Object> r : e.getValue()) {
                if ("handlerError".equals(r.get("kind"))) {
                    errors++;
                    continue;
                }
                byClass.merge(String.valueOf(r.get("eventClass")), 1, Integer::sum);
                Object t = r.get("eventType");
                if (t == null && r.get("otherInfo") instanceof Map<?, ?> oi && oi.get("getEventType") != null) {
                    t = "(non-product IEvent) " + oi.get("getEventType");
                }
                if (t != null) {
                    byType.merge(String.valueOf(t), 1, Integer::sum);
                }
                if (r.get("otherInfo") instanceof Map<?, ?> oi) {
                    if (oi.get("getSequenceId") instanceof Map<?, ?> sid) {
                        seqIds.add(sid.get("id"));
                    }
                    if (oi.get("getProductName") != null) {
                        products.add(String.valueOf(oi.get("getProductName")));
                    }
                }
            }
            m.put("totalEvents", e.getValue().size() - errors);
            m.put("handlerErrors", errors);
            m.put("byEventClass", byClass);
            m.put("byEventType", byType);
            m.put("distinctSequenceIds", new ArrayList<>(seqIds));
            m.put("products", new ArrayList<>(products));
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("scenarioStatus", sc.status());
        out.put("perScenario", byScenario);
        return out;
    }
}
