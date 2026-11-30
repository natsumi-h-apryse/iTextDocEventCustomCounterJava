package com.example.itextevent;

import com.itextpdf.commons.actions.AbstractEventWrapper;
import com.itextpdf.commons.actions.AbstractProductProcessITextEvent;
import com.itextpdf.commons.actions.data.ProductData;
import com.itextpdf.commons.actions.sequence.SequenceId;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Collects every value that the event exposes through PUBLIC no-arg getters (get* / is*),
 * so nothing is guessed: if a getter exists it is called, if it throws, the failure is recorded.
 */
final class EventIntrospector {
    static final String UNAVAILABLE = "取得不可";

    private EventIntrospector() {
    }

    static Map<String, Object> publicGetters(Object event, int depth) {
        Map<String, Object> out = new LinkedHashMap<>();
        Method[] methods = event.getClass().getMethods();
        Arrays.sort(methods, Comparator.comparing(Method::getName));
        for (Method m : methods) {
            String n = m.getName();
            if (m.getParameterCount() != 0 || Modifier.isStatic(m.getModifiers())
                    || n.equals("getClass") || n.equals("hashCode") || n.equals("toString")
                    || !(n.startsWith("get") || n.startsWith("is"))) {
                continue;
            }
            if (!Modifier.isPublic(m.getDeclaringClass().getModifiers())) {
                // public method declared on a non-public class: try via accessible public type
                try {
                    m.setAccessible(true);
                } catch (RuntimeException e) {
                    out.put(n, UNAVAILABLE + " (" + e.getClass().getSimpleName() + ")");
                    continue;
                }
            }
            try {
                out.put(n, simplify(m.invoke(event), depth));
            } catch (ReflectiveOperationException | RuntimeException e) {
                Throwable c = e.getCause() != null ? e.getCause() : e;
                out.put(n, UNAVAILABLE + " (" + c.getClass().getSimpleName() + ")");
            }
        }
        return out;
    }

    static Object simplify(Object v, int depth) {
        if (v == null || v instanceof String || v instanceof Number || v instanceof Boolean) {
            return v;
        }
        if (v instanceof Enum<?> e) {
            return e.name();
        }
        if (v instanceof Class<?> c) {
            return c.getName();
        }
        if (v instanceof SequenceId s) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", s.getId());
            return m;
        }
        if (v instanceof ProductData p) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("publicProductName", p.getPublicProductName());
            m.put("productName", p.getProductName());
            m.put("version", p.getVersion());
            m.put("minCompatibleLicensingModuleVersion", p.getMinCompatibleLicensingModuleVersion());
            return m;
        }
        if (v instanceof Collection<?> c) {
            List<Object> l = new ArrayList<>();
            for (Object o : c) {
                l.add(simplify(o, depth));
            }
            return l;
        }
        if (v instanceof AbstractProductProcessITextEvent || v instanceof AbstractEventWrapper) {
            if (depth <= 0) {
                return v.getClass().getName();
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("javaClass", v.getClass().getName());
            m.putAll(publicGetters(v, depth - 1));
            return m;
        }
        // Unknown object type: only record its class, never its contents (may contain document data)
        return "<" + v.getClass().getName() + ">";
    }
}
