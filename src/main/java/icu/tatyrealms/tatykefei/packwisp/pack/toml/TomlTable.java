package icu.tatyrealms.tatykefei.packwisp.pack.toml;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * TOML 表
 */
public final class TomlTable {
    private final Map<String, Object> values = new LinkedHashMap<String, Object>();

    public Map<String, Object> raw() {
        return Collections.unmodifiableMap(values);
    }

    public boolean contains(String key) {
        return values.containsKey(key);
    }

    public Object get(String key) {
        return values.get(key);
    }

    public TomlTable getTable(String key) {
        Object value = values.get(key);
        return value instanceof TomlTable ? (TomlTable) value : null;
    }

    @SuppressWarnings("unchecked")
    public List<TomlTable> getTableArray(String key) {
        Object value = values.get(key);
        return value instanceof List ? (List<TomlTable>) value : null;
    }

    public String getString(String key) {
        Object value = values.get(key);
        return value instanceof String ? (String) value : null;
    }

    public Boolean getBoolean(String key) {
        Object value = values.get(key);
        return value instanceof Boolean ? (Boolean) value : null;
    }

    public Long getLong(String key) {
        Object value = values.get(key);
        return value instanceof Long ? (Long) value : null;
    }

    public Double getDouble(String key) {
        Object value = values.get(key);
        return value instanceof Double ? (Double) value : null;
    }

    @SuppressWarnings("unchecked")
    public List<Object> getArray(String key) {
        Object value = values.get(key);
        return value instanceof List ? (List<Object>) value : null;
    }

    public List<String> getStringArray(String key) {
        List<Object> array = getArray(key);
        if (array == null) {
            return null;
        }
        List<String> result = new ArrayList<String>();
        for (Object item : array) {
            if (item instanceof String) {
                result.add((String) item);
            }
        }
        return result;
    }

    void put(String key, Object value) {
        values.put(key, value);
    }
}
