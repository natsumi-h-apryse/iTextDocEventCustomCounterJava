package com.example.itextevent;

import com.itextpdf.licensing.base.LicenseKey;
import com.itextpdf.licensing.base.info.LicenseInfo;
import com.itextpdf.licensing.base.info.LimitInfo;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Loads the license JSON whose path comes from configuration. Logs only non-secret metadata. */
final class LicenseLoader {
    private LicenseLoader() {
    }

    static Map<String, Object> load(String path) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (path == null) {
            result.put("licenseLoaded", false);
            result.put("reason", "ITEXT_LICENSE_FILE / itext.license.file not set");
            return result;
        }
        File f = new File(path);
        if (!f.isFile()) {
            result.put("licenseLoaded", false);
            result.put("reason", "license file not found (path not logged)");
            return result;
        }
        try {
            LicenseKey.loadLicenseFile(f);
            result.put("licenseLoaded", true);
            List<Map<String, Object>> infos = new ArrayList<>();
            for (LicenseInfo li : LicenseKey.getLoadedLicensesInfo()) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("product", li.getProduct());
                m.put("licenseType", String.valueOf(li.getLicenseType()));
                m.put("expire", li.getExpire() == null ? null : li.getExpire().toInstant().toString());
                if (li.getLimitsInfo() != null) {
                    LimitInfo def = li.getLimitsInfo().getDefaultLimit();
                    m.put("defaultLimit", def == null ? null : limit(def));
                    Map<String, Object> ev = new LinkedHashMap<>();
                    if (li.getLimitsInfo().getEventsLimitInfo() != null) {
                        li.getLimitsInfo().getEventsLimitInfo().forEach((k, v) -> ev.put(k, limit(v)));
                    }
                    m.put("eventsLimitInfo", ev);
                } else {
                    m.put("limitsInfo", null);
                }
                infos.add(m);
            }
            result.put("loadedLicenses", infos);
        } catch (RuntimeException e) {
            result.put("licenseLoaded", false);
            result.put("reason", e.getClass().getName() + ": " + e.getMessage());
        }
        return result;
    }

    private static Map<String, Object> limit(LimitInfo l) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("type", String.valueOf(l.getLimitType()));
        m.put("total", l.getTotalVolume());
        m.put("remaining", l.getRemainingVolume());
        return m;
    }
}
